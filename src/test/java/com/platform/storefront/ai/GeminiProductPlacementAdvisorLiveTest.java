package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.genai.Models;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.config.ai.GeminiResilienceFixtures;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.FolderPath;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.Placement.NewFolderPlacement;
import com.platform.storefront.service.catalog.PlacementRequest;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;

@Tag("live")
@EnabledIfEnvironmentVariable(named = "GOOGLE_APPLICATION_CREDENTIALS", matches = ".+")
@EnabledIfEnvironmentVariable(named = "STOREFRONT_VERTEX_PROJECT_ID", matches = ".+")
class GeminiProductPlacementAdvisorLiveTest {

    private static final String DEFAULT_MODEL = "gemini-3.1-flash-lite";
    private static final String DEFAULT_LOCATION = "global";
    private static final Duration LIVE_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration LIVE_RETRY_WAIT = Duration.ofSeconds(1);
    private static final List<FolderPath> OFFERED_FOLDERS = List.of(
            new FolderPath("folder-bev", "Beverages"),
            new FolderPath("folder-snacks", "Snacks"));

    @Test
    void advise_shouldReturnValidPlacement_whenCalledAgainstVertexAi() {
        var properties = liveProperties();
        var advisor = new GeminiProductPlacementAdvisor(
                providerOf(GeminiResilienceFixtures.productionModels(properties)),
                properties,
                new PlacementPromptBuilder(properties),
                new PlacementSchemaFactory(),
                new PlacementAnswerValidator(),
                GeminiResilienceFixtures.productionCircuitBreaker(properties),
                GeminiResilienceFixtures.productionRetry(properties));
        var request = new PlacementRequest("JUICE ORANGE 1L TETRA NFC", "Juices and nectars", OFFERED_FOLDERS);

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isNotBlank().hasSizeLessThanOrEqualTo(100);
        assertThat(placement.description()).isNotBlank().hasSizeLessThanOrEqualTo(300);
        assertPlacedAmongOfferedFolders(placement);
    }

    private static AiProperties liveProperties() {
        var base = AiTestFixtures.properties();
        return new AiProperties(
                System.getenv("STOREFRONT_VERTEX_PROJECT_ID"),
                System.getenv().getOrDefault("STOREFRONT_VERTEX_LOCATION", DEFAULT_LOCATION),
                System.getenv().getOrDefault("STOREFRONT_AI_MODEL", DEFAULT_MODEL),
                base.thinkingLevel(),
                LIVE_TIMEOUT,
                base.maxAttempts(),
                LIVE_RETRY_WAIT,
                base.circuitBreaker(),
                base.prompt());
    }

    private static void assertPlacedAmongOfferedFolders(Placement placement) {
        var offeredIds = OFFERED_FOLDERS.stream().map(FolderPath::folderId).toList();
        switch (placement) {
            case ExistingFolderPlacement existing -> assertThat(existing.folderId()).isIn(offeredIds);
            case NewFolderPlacement created -> {
                assertThat(created.parentFolderId()).isIn(validParentIds(offeredIds));
                assertThat(created.segments()).isNotEmpty().allSatisfy(segment -> assertThat(segment).isNotBlank());
            }
        }
    }

    private static List<String> validParentIds(List<String> offeredIds) {
        return Stream.concat(Stream.of(Folders.ROOT_ID), offeredIds.stream()).toList();
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<Models> providerOf(Models models) {
        ObjectProvider<Models> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(models);
        return provider;
    }
}
