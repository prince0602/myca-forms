package com.mynx.myca500.patient_forms.integration.cobalt;

import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException.Reason;
//import com.mynx.myca500.patient_forms.integration.LinkSessionRequest;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatient;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

class CobaltIntegrationProviderTest {

    static final String BASE = "https://cobalt.test";
    MockRestServiceServer server;
    CobaltIntegrationProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new CobaltIntegrationProvider(builder,
                new CobaltProperties(BASE, "test-client", "test-secret", " shared-token ", Duration.ofSeconds(1), Duration.ofSeconds(1)));
    }

    @Test
    void sharedAccessTokenIsTrimmedAndOptional() {
        assertThat(provider.sharedAccessToken()).contains("shared-token");
        assertThat(new CobaltIntegrationProvider(RestClient.builder(),
                new CobaltProperties(BASE, "id", "secret", "", Duration.ofSeconds(1), Duration.ofSeconds(1)))
                .sharedAccessToken()).isEmpty();
    }

    // Cobalt link flow disabled for now: access tokens are attached by an operator with the
    // usage-admin 'import-integration-token' command. Uncomment to restore in-app linking.
//    @Test
//    void createLinkSessionSendsCredentialsOrgAndEmrName() {
//        server.expect(requestTo(BASE + "/link/token/create"))
//                .andExpect(method(HttpMethod.POST))
//                .andExpect(header("client_id", "test-client"))
//                .andExpect(header("client_secret", "test-secret"))
//                .andExpect(headerDoesNotExist("access_token"))
//                .andExpect(content().json("""
//                        {"user_id":"conn-1","org_id":"conn-1","emr_name":"Athena",
//                         "emr_instance_domain":"https://clinic.example.com"}""", true))
//                .andRespond(withSuccess("{\"success\":true,\"token\":\"link-abc\"}", MediaType.APPLICATION_JSON));

//        String token = provider.createLinkSession(new LinkSessionRequest("conn-1", "conn-1",
//                IntegrationProduct.ATHENAHEALTH, "https://clinic.example.com", null));

//        assertThat(token).isEqualTo("link-abc");
//        server.verify();
//    }

//    @Test
//    void everyProductHasAnEmrName() {
//        for (IntegrationProduct product : IntegrationProduct.values()) {
//            server.reset();
//            server.expect(requestTo(BASE + "/link/token/create"))
//                    .andRespond(withSuccess("{\"success\":true,\"token\":\"t\"}", MediaType.APPLICATION_JSON));
//            assertThat(provider.createLinkSession(new LinkSessionRequest("u", "o", product, "https://x.example.com", null)))
//                    .isEqualTo("t");
//        }
//    }

//    @Test
//    void updateModeSendsExistingAccessTokenAndNoEmrFields() {
//        server.expect(requestTo(BASE + "/link/token/create"))
//                .andExpect(content().json("""
//                        {"user_id":"conn-1","org_id":"conn-1","access_token":"acc-old"}""", true))
//                .andRespond(withSuccess("{\"success\":true,\"token\":\"link-2\"}", MediaType.APPLICATION_JSON));

//        assertThat(provider.createLinkSession(new LinkSessionRequest("conn-1", "conn-1",
//                IntegrationProduct.ATHENAHEALTH, "ehr.example.com", "acc-old"))).isEqualTo("link-2");
//        server.verify();
//    }

//    @Test
//    void exchangeWithoutSuccessIsRejected() {
//        server.expect(requestTo(BASE + "/link/token/exchange?public_token=p"))
//                .andRespond(withSuccess("{\"success\":false,\"token\":\"x\"}", MediaType.APPLICATION_JSON));

//        assertThatThrownBy(() -> provider.exchangeLinkToken("p"))
//                .isInstanceOfSatisfying(IntegrationProviderException.class,
//                        e -> assertThat(e.getReason()).isEqualTo(Reason.REJECTED));
//    }

//    @Test
//    void linkTokenWithoutSuccessIsRejected() {
//        server.expect(requestTo(BASE + "/link/token/create"))
//                .andRespond(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON));

//        assertThatThrownBy(() -> provider.createLinkSession(new LinkSessionRequest("u", "o",
//                IntegrationProduct.ECLINICALWORKS, "https://x.example.com", null)))
//                .isInstanceOfSatisfying(IntegrationProviderException.class,
//                        e -> assertThat(e.getReason()).isEqualTo(Reason.REJECTED));
//    }

//    @Test
//    void exchangeReturnsAccessToken() {
//        server.expect(requestTo(BASE + "/link/token/exchange?public_token=pub%2B1"))
//                .andExpect(method(HttpMethod.GET))
//                .andExpect(header("client_secret", "test-secret"))
//                .andRespond(withSuccess("{\"success\":true,\"token\":\"acc-1\"}", MediaType.APPLICATION_JSON));

//        assertThat(provider.exchangeLinkToken("pub+1")).isEqualTo("acc-1");
//        server.verify();
//    }

//    @Test
//    void exchangeBadRequestIsRejectedWithoutProviderMessage() {
//        server.expect(requestTo(BASE + "/link/token/exchange?public_token=old"))
//                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
//                        .body("{\"error\":\"Cobalt says the token expired\"}"));

//        assertThatThrownBy(() -> provider.exchangeLinkToken("old"))
//                .isInstanceOfSatisfying(IntegrationProviderException.class, e -> {
//                    assertThat(e.getReason()).isEqualTo(Reason.REJECTED);
//                    assertThat(e.getMessage()).doesNotContain("Cobalt");
//                });
//    }

    @Test
    void searchPatientsMapsContactFieldsAndDropsClinicalData() {
        server.expect(requestTo(BASE + "/v1/patients?first_name=Jane&last_name=O%27Doe&page=1&page_size=25&dob=1980-01-15"))
                .andExpect(header("access_token", "acc-1"))
                .andExpect(queryParam("dob", "1980-01-15"))
                .andRespond(withSuccess(PATIENTS_JSON, MediaType.APPLICATION_JSON));

        ProviderPatientPage page = provider.searchPatients("acc-1",
                new PatientQuery("Jane", "O'Doe", LocalDate.of(1980, 1, 15), 25));

        assertThat(page.totalCount()).isEqualTo(40);
        assertThat(page.accessDegraded()).isFalse();
        assertThat(page.patients()).hasSize(1);
        ProviderPatient p = page.patients().get(0);
        assertThat(p.externalId()).isEqualTo("a1b2c3");
        assertThat(p.sourceId()).isEqualTo("12345");
        assertThat(p.dob()).isEqualTo(LocalDate.of(1980, 1, 15));
        assertThat(p.email()).isEqualTo("jane.doe@example.com");
        assertThat(p.bestPhone()).isEqualTo("(555) 123-4567");
        assertThat(p.homePhone()).isEqualTo("(555) 000-1111");
        assertThat(p.formattedAddress()).isEqualTo("123 Main Street, Los Angeles, CA 90001");
        assertThat(p.sourceFields()).containsKeys("mrn", "ehrId", "sex", "status")
                .doesNotContainKeys("medications", "problems", "vitals", "insurances", "race");
        server.verify();
    }

    @Test
    void missingNameIsLeftOutOfTheQuery() {
        server.expect(requestTo(BASE + "/v1/patients?first_name=John&page=1&page_size=25"))
                .andRespond(withSuccess("{\"success\":true,\"patients\":[],\"pagination\":{\"current_page\":1,"
                        + "\"total_pages\":0,\"total_count\":0,\"page_size\":25}}", MediaType.APPLICATION_JSON));

        provider.searchPatients("acc", new PatientQuery("John", null, null, 25));

        server.verify();
    }

    @Test
    void accessDeniedWarningInHeaderMarksPageDegraded() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(CobaltIntegrationProvider.WARNING_HEADER, "EHR_DATA_MODEL_ACCESS_DENIED: restore access");
        server.expect(requestTo(BASE + "/v1/patients?first_name=A&last_name=B&page=1&page_size=25"))
                .andRespond(withSuccess("{\"success\":true,\"patients\":[],\"pagination\":{\"current_page\":1,"
                        + "\"total_pages\":0,\"total_count\":0,\"page_size\":25}}", MediaType.APPLICATION_JSON)
                        .headers(headers));

        ProviderPatientPage page = provider.searchPatients("acc", new PatientQuery("A", "B", null, 25));

        assertThat(page.accessDegraded()).isTrue();
        assertThat(page.patients()).isEmpty();
    }

    @Test
    void accessDeniedWarningInBodyMarksPageDegraded() {
        server.expect(requestTo(BASE + "/v1/patients?first_name=A&last_name=B&page=1&page_size=25"))
                .andRespond(withSuccess("{\"success\":true,\"patients\":[],\"warnings\":[\"EHR_DATA_MODEL_ACCESS_DENIED\"]}",
                        MediaType.APPLICATION_JSON));

        assertThat(provider.searchPatients("acc", new PatientQuery("A", "B", null, 25)).accessDegraded()).isTrue();
    }

    @Test
    void unauthorizedSearchIsReportedAsUnauthorized() {
        server.expect(requestTo(BASE + "/v1/patients?first_name=A&last_name=B&page=1&page_size=25"))
                .andRespond(withUnauthorizedRequest());

        assertThatThrownBy(() -> provider.searchPatients("acc", new PatientQuery("A", "B", null, 25)))
                .isInstanceOfSatisfying(IntegrationProviderException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.UNAUTHORIZED));
    }

    @Test
    void serverErrorsAndRateLimitsAreUnavailable() {
        assertThat(CobaltIntegrationProvider.reasonFor(HttpStatus.INTERNAL_SERVER_ERROR)).isEqualTo(Reason.UNAVAILABLE);
        assertThat(CobaltIntegrationProvider.reasonFor(HttpStatus.TOO_MANY_REQUESTS)).isEqualTo(Reason.UNAVAILABLE);
        assertThat(CobaltIntegrationProvider.reasonFor(HttpStatus.FORBIDDEN)).isEqualTo(Reason.UNAUTHORIZED);
        assertThat(CobaltIntegrationProvider.reasonFor(HttpStatus.UNPROCESSABLE_ENTITY)).isEqualTo(Reason.REJECTED);
    }

    @Test
    void missingSecretFailsAtStartup() {
        assertThatThrownBy(() -> new CobaltIntegrationProvider(
                new CobaltProperties(BASE, "id", " ", null, Duration.ofSeconds(1), Duration.ofSeconds(1))))
                .isInstanceOf(IllegalStateException.class);
    }

    static final String PATIENTS_JSON = """
            {
              "success": true,
              "patients": [{
                "id": "a1b2c3", "ehr_id": "patient-emr-123", "mrn": "12345",
                "first_name": "Jane", "middle_name": "Anne", "last_name": "Doe",
                "dob": "1980-01-15", "sex": "female", "race": "White", "ethnicity": "x", "deceased": false,
                "email": "jane.doe@example.com", "phone": "(555) 123-4567", "cell_phone": null,
                "phone_numbers": {"primary": "(555) 123-4567", "cell": "(555) 987-6543", "home": "(555) 000-1111", "work": null},
                "insurance_name": "Blue Cross", "address_street": "123 Main Street", "address_city": "Los Angeles",
                "address_state": "CA", "address_zip": "90001", "status": "active", "inactivated_at": null,
                "medications": [{"name": "Lisinopril 10mg"}], "problems": [{"code": "I10"}],
                "vitals": {"blood_pressure": "120/80"}, "insurances": [{"insurance_name": "Blue Cross"}],
                "object_metadata": {"source": "ehr_sync", "live_fetched_at": null}
              }, {
                "id": "", "first_name": "No", "last_name": "Id"
              }],
              "pagination": {"current_page": 1, "total_pages": 2, "total_count": 40, "page_size": 25}
            }""";

    @Test
    void loggableBodyRedactsTokensAndSecrets() {
        String body = "{\"error\":\"Forbidden\",\"access_token\":\"acc-123\",\"client_secret\":\"s3cr\\\"et\","
                + "\"public_token\": \"pt_1\"}";

        String logged = CobaltIntegrationProvider.loggableBody(body);

        assertThat(logged).contains("\"error\":\"Forbidden\"")
                .contains("\"access_token\":\"[REDACTED]\"")
                .contains("\"client_secret\":\"[REDACTED]\"")
                .contains("\"public_token\": \"[REDACTED]\"")
                .doesNotContain("acc-123", "s3cr", "pt_1");
    }

    @Test
    void loggableBodyFlattensAndTruncates() {
        assertThat(CobaltIntegrationProvider.loggableBody(null)).isEqualTo("<empty body>");
        assertThat(CobaltIntegrationProvider.loggableBody("line1\n  line2")).isEqualTo("line1 line2");
        String logged = CobaltIntegrationProvider.loggableBody("x".repeat(2000));
        assertThat(logged).hasSize(CobaltIntegrationProvider.MAX_LOGGED_BODY_LENGTH + "...(truncated)".length())
                .endsWith("...(truncated)");
    }

//    @Test
//    void forbiddenLinkTokenCreateIsUnauthorized() {
//        server.expect(requestTo(BASE + "/link/token/create"))
//                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
//                        .body("{\"error\":\"Link not enabled\"}"));

//        assertThatThrownBy(() -> provider.createLinkSession(new LinkSessionRequest("u", "o",
//                IntegrationProduct.ECLINICALWORKS, "https://x.example.com", null)))
//                .isInstanceOfSatisfying(IntegrationProviderException.class, e -> {
//                    assertThat(e.getReason()).isEqualTo(Reason.UNAUTHORIZED);
//                    assertThat(e.getMessage()).doesNotContain("Link not enabled");
//                });
//    }
}
