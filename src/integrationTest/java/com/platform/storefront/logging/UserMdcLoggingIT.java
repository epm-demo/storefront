package com.platform.storefront.logging;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "logging.structured.format.console=ecs")
@DirtiesContext
class UserMdcLoggingIT extends IntegrationTest {

    @Autowired
    private ClientRepository clientRepository;

    @Test
    void request_shouldLogCallerSubjectOnEveryLine_whenAuthenticated(CapturedOutput output) {
        var client = newClient(DEFAULT_PRICE_TYPE_ID);
        clientRepository.save(client);

        var result = post(asClient(client),
                Map.of("reportType", "sales-by-product", "from", "2026-11-01", "to", "2026-11-30"), "/reports");

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        assertThat(output.getAll().lines().filter(line -> line.contains("REPORT_REQUESTED")))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line)
                        .contains("\"userId\":\"" + client.getSubjectId() + "\""));
    }
}
