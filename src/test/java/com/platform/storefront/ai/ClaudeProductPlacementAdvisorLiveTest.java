package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.config.ai.ClaudeResilienceFixtures;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.FolderPath;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.Placement.NewFolderPlacement;
import com.platform.storefront.service.catalog.PlacementRequest;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

@Tag("live")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class ClaudeProductPlacementAdvisorLiveTest {

    private static final List<FolderPath> OFFERED_FOLDERS = List.of(
            new FolderPath("folder-bev", "Beverages"),
            new FolderPath("folder-bev-juice", "Beverages > Juices"),
            new FolderPath("folder-household", "Household"),
            new FolderPath("folder-snacks", "Snacks"));

    private static AiProperties properties;
    private static ClaudeProductPlacementAdvisor advisor;

    @BeforeAll
    static void createAdvisorFromApplicationSettings() throws IOException {
        properties = applicationAiProperties();
        advisor = new ClaudeProductPlacementAdvisor(
                providerOf(ClaudeResilienceFixtures.productionMessages(properties)),
                properties,
                new PlacementPromptBuilder(properties),
                new PlacementSchemaFactory(),
                new PlacementAnswerValidator(),
                ClaudeResilienceFixtures.productionCircuitBreaker(properties),
                ClaudeResilienceFixtures.productionBulkhead(properties),
                ClaudeResilienceFixtures.productionRetry(properties));
    }

    @ParameterizedTest
    @MethodSource("products")
    void advise_shouldReturnValidPlacement_whenCalledAgainstClaude(PlacementRequest request) {
        var startedAt = System.nanoTime();
        var placement = advisor.advise(request);
        var latencyMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();

        report(request, placement, latencyMs);
        assertThat(placement.storefrontName()).isNotBlank().hasSizeLessThanOrEqualTo(100);
        assertThat(placement.description()).isNotBlank().hasSizeLessThanOrEqualTo(300);
        assertPlacedAmongOfferedFolders(placement);
    }

    private static Stream<PlacementRequest> products() {
        return Stream.of(
                new PlacementRequest("JUICE ORANGE 1L TETRA NFC", "Juices and nectars", OFFERED_FOLDERS),
                new PlacementRequest("NOTEBOOK A5 SQ 96SH", "Stationery", OFFERED_FOLDERS));
    }

    private static void report(PlacementRequest request, Placement placement, long latencyMs) {
        System.out.printf("LIVE model=%s thinking=%s effort=%s latencyMs=%d%n", properties.model(),
                properties.thinking(), properties.effort(), latencyMs);
        System.out.printf("LIVE input product=\"%s\" category=\"%s\"%n", request.productName(), request.categoryName());
        var numbering = new NumberedTree(request.folders());
        for (var index = 0; index < numbering.folders().size(); index++) {
            System.out.printf("LIVE input folder %s: %s%n", numbering.ids().get(index),
                    numbering.folders().get(index).path());
        }
        System.out.printf("LIVE output %s%n", placement);
    }

    private static AiProperties applicationAiProperties() throws IOException {
        var defaultDocument = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yaml"))
                .getFirst();
        var environment = new StandardEnvironment();
        environment.getPropertySources().addLast(defaultDocument);
        return Binder.get(environment).bindOrCreate("storefront.ai", AiProperties.class);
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
    private static ObjectProvider<MessageService> providerOf(MessageService messages) {
        ObjectProvider<MessageService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(messages);
        return provider;
    }
}
