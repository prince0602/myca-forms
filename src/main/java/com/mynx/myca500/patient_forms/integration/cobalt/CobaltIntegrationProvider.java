package com.mynx.myca500.patient_forms.integration.cobalt;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
//import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
//import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.integration.IntegrationProvider;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException;
import com.mynx.myca500.patient_forms.integration.IntegrationProviderException.Reason;
//import com.mynx.myca500.patient_forms.integration.LinkSessionRequest;
import com.mynx.myca500.patient_forms.integration.PatientQuery;
import com.mynx.myca500.patient_forms.integration.ProviderPatient;
import com.mynx.myca500.patient_forms.integration.ProviderPatientPage;
import lombok.extern.slf4j.Slf4j;
import com.mynx.myca500.patient_forms.config.ConditionalOnNonBlankProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;


@Slf4j
@Component
@EnableConfigurationProperties(CobaltProperties.class)
@ConditionalOnNonBlankProperty("integrations.cobalt.client-id")
public class CobaltIntegrationProvider implements IntegrationProvider {

    static final String ACCESS_DENIED_WARNING = "EHR_DATA_MODEL_ACCESS_DENIED";
    static final String WARNING_HEADER = "Cobalt-Warning";
    static final int MAX_LOGGED_BODY_LENGTH = 500;
    private static final Pattern SENSITIVE_JSON_VALUE = Pattern.compile(
            "(\"[^\"]*(?:token|secret|password|client_id)[^\"]*\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*\"",
            Pattern.CASE_INSENSITIVE);


//    private static final Map<IntegrationProduct, String> EMR_NAMES = Map.of(
//            IntegrationProduct.ECLINICALWORKS, "eClinicalWorks",
//            IntegrationProduct.ATHENAHEALTH, "Athena",
//            IntegrationProduct.PRACTICE_FUSION, "PracticeFusion",
//            IntegrationProduct.MODMED_EMA, "ModmedEMA",
//            IntegrationProduct.MODMED_GASTRO, "ModmedGastro");

    private final RestClient client;
    private final String sharedAccessToken;

    @Autowired
    public CobaltIntegrationProvider(CobaltProperties properties) {
        this(RestClient.builder().requestFactory(timeouts(properties)), properties);
    }


    CobaltIntegrationProvider(RestClient.Builder builder, CobaltProperties properties) {
        if (isBlank(properties.clientId()) || isBlank(properties.clientSecret())) {
            throw new IllegalStateException("integrations.cobalt.client-id and client-secret must both be set");
        }
        this.sharedAccessToken = trim(properties.accessToken());
        this.client = builder
                .baseUrl(properties.baseUrl())
                .defaultHeader("client_id", properties.clientId())
                .defaultHeader("client_secret", properties.clientSecret())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private static SimpleClientHttpRequestFactory timeouts(CobaltProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(properties.readTimeout());
        return factory;
    }


//    @Override
//    public String createLinkSession(LinkSessionRequest request) {
//        String emrName = EMR_NAMES.get(request.product());
//        if (emrName == null) {
//            throw new IllegalArgumentException("No EMR name mapped for " + request.product());
//        }
//        LinkTokenRequest payload = request.updateMode()
//                ? new LinkTokenRequest(request.userRef(), request.orgRef(), null, null, request.existingAccessToken())
//                : new LinkTokenRequest(request.userRef(), request.orgRef(), emrName, request.emrInstanceDomain(), null);
//        LinkTokenResponse body = call("link token create", true, () -> client.post()
//                .uri("/link/token/create")
//                .contentType(MediaType.APPLICATION_JSON)
//                .body(payload)
//                .retrieve()
//                .body(LinkTokenResponse.class));
//        if (body == null || !Boolean.TRUE.equals(body.success()) || isBlank(body.token())) {
//            throw new IntegrationProviderException(Reason.REJECTED, "Link token create returned no token");
//        }
//        return body.token();
//    }

//    @Override
//    public String exchangeLinkToken(String publicToken) {
//        ExchangeResponse body = call("link token exchange", true, () -> client.get()
//                .uri(b -> b.path("/link/token/exchange").queryParam("public_token", "{t}").build(publicToken))
//                .retrieve()
//                .body(ExchangeResponse.class));
//        if (body == null || !Boolean.TRUE.equals(body.success()) || isBlank(body.token())) {
//            throw new IntegrationProviderException(Reason.REJECTED, "Link token exchange returned no access token");
//        }
//        return body.token();
//    }

    @Override
    public Optional<String> sharedAccessToken() {
        return Optional.ofNullable(sharedAccessToken);
    }

    @Override
    public ProviderPatientPage searchPatients(String accessToken, PatientQuery query) {
        log.info("EMR link provider patients search: GET /v1/patients page_size={} dob_filter={}",
                query.pageSize(), query.dob() != null);
        long started = System.nanoTime();
        ResponseEntity<PatientsResponse> response;
        try {
            response = call("patients search", false, () -> client.get()
                    .uri(b -> {
                        URI uri = patientsUri(query).apply(b);
                        log.info("EMR link provider patients search request: GET {} (headers: client_id, client_secret, "
                                + "access_token={})", uri, isBlank(accessToken) ? "MISSING" : "set");
                        return uri;
                    })
                    .header("access_token", accessToken)
                    .retrieve()
                    .toEntity(PatientsResponse.class));
        } catch (IntegrationProviderException e) {
            log.warn("EMR link provider patients search failed after {} ms: {}", elapsedMs(started), e.getReason());
            throw e;
        }
        PatientsResponse body = response.getBody();
        if (body == null || !Boolean.TRUE.equals(body.success()) || body.patients() == null) {
            log.warn("EMR link provider patients search returned HTTP {} in {} ms without a patient list (success={})",
                    response.getStatusCode().value(), elapsedMs(started), body == null ? null : body.success());
            throw new IntegrationProviderException(Reason.UNAVAILABLE, "Patients search returned no patient list");
        }
        boolean degraded = hasAccessDeniedWarning(body.warnings(), response.getHeaders().get(WARNING_HEADER));
        if (degraded) {
            log.warn("EMR link provider reported lost EMR access for a connection");
        }
        List<ProviderPatient> patients = body.patients().stream()
                .filter(p -> !isBlank(p.id()))
                .map(CobaltIntegrationProvider::toPatient)
                .toList();
        long total = body.pagination() != null && body.pagination().totalCount() != null
                ? body.pagination().totalCount() : patients.size();
        int dropped = body.patients().size() - patients.size();
        long missingDob = body.patients().stream().filter(p -> isBlank(p.dob())).count();
        long badDob = body.patients().stream()
                .filter(p -> !isBlank(p.dob()) && parseDate(p.dob()) == null).count();

        log.info("EMR link provider patients search returned HTTP {} in {} ms: {} patients (total {}, dropped without id {}), "
                        + "missingDob={}, unparseableDob={}, warnings={}, degraded={}",
                response.getStatusCode().value(), elapsedMs(started), patients.size(), total, dropped,
                missingDob, badDob, body.warnings() == null ? 0 : body.warnings().size(), degraded);

        return new ProviderPatientPage(patients, total, degraded);
    }

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }

    private static Function<UriBuilder, URI> patientsUri(PatientQuery query) {
        return b -> {
            b.path("/v1/patients");
            Map<String, String> vars = new HashMap<>();
            if (!isBlank(query.firstName())) {
                b.queryParam("first_name", "{first}");
                vars.put("first", query.firstName());
            }
            if (!isBlank(query.lastName())) {
                b.queryParam("last_name", "{last}");
                vars.put("last", query.lastName());
            }
            b.queryParam("page", 1).queryParam("page_size", query.pageSize());
            if (query.dob() != null) {
                b.queryParam("dob", query.dob().toString());
            }
            return b.build(vars);
        };
    }

    static boolean hasAccessDeniedWarning(List<String> bodyWarnings, List<String> headerWarnings) {
        return containsAccessDenied(bodyWarnings) || containsAccessDenied(headerWarnings);
    }

    private static boolean containsAccessDenied(List<String> warnings) {
        return warnings != null && warnings.stream().anyMatch(w -> w != null && w.contains(ACCESS_DENIED_WARNING));
    }


    private <T> T call(String operation, boolean logErrorBody, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            if (logErrorBody) {
                log.warn("EMR link provider {} failed with HTTP {}: {}", operation, status.value(),
                        loggableBody(e.getResponseBodyAsString()));
            } else {
                log.warn("EMR link provider {} failed with HTTP {}", operation, status.value());
            }
            throw new IntegrationProviderException(reasonFor(status), operation + " failed with HTTP " + status.value());
        } catch (ResourceAccessException e) {
            log.warn("EMR link provider {} unreachable: {}", operation, e.getClass().getSimpleName());
            throw new IntegrationProviderException(Reason.UNAVAILABLE, operation + " unreachable", e);
        } catch (RestClientException e) {
            log.warn("EMR link provider {} returned an unreadable response", operation);
            throw new IntegrationProviderException(Reason.UNAVAILABLE, operation + " unreadable response", e);
        }
    }

    static String loggableBody(String body) {
        if (isBlank(body)) {
            return "<empty body>";
        }
        String redacted = SENSITIVE_JSON_VALUE.matcher(body).replaceAll("$1\"[REDACTED]\"")
                .replaceAll("\\s+", " ").trim();
        return redacted.length() > MAX_LOGGED_BODY_LENGTH
                ? redacted.substring(0, MAX_LOGGED_BODY_LENGTH) + "...(truncated)" : redacted;
    }

    static Reason reasonFor(HttpStatusCode status) {
        int code = status.value();
        if (code == 401 || code == 403) {
            return Reason.UNAUTHORIZED;
        }
        if (status.is4xxClientError() && code != 408 && code != 429) {
            return Reason.REJECTED;
        }
        return Reason.UNAVAILABLE;
    }

    private static ProviderPatient toPatient(CobaltPatient p) {
        PhoneNumbers phones = p.phoneNumbers() != null ? p.phoneNumbers() : new PhoneNumbers(null, null, null, null);
        return new ProviderPatient(p.id(), p.ehrId(), p.mrn(), trim(p.firstName()), trim(p.middleName()),
                trim(p.lastName()), parseDate(p.dob()), p.sex(), trim(p.email()),
                firstNonBlank(p.phone(), phones.primary()), firstNonBlank(p.cellPhone(), phones.cell()),
                phones.home(), phones.work(), p.addressStreet(), p.addressCity(), p.addressState(), p.addressZip(),
                p.status(), p.inactivatedAt());
    }

    private static LocalDate parseDate(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value.length() > 10 ? value.substring(0, 10) : value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String firstNonBlank(String a, String b) {
        return !isBlank(a) ? a : isBlank(b) ? null : b;
    }

    private static String trim(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }



//    @JsonInclude(JsonInclude.Include.NON_NULL)
//    record LinkTokenRequest(@JsonProperty("user_id") String userId, @JsonProperty("org_id") String orgId,
//                            @JsonProperty("emr_name") String emrName,
//                            @JsonProperty("emr_instance_domain") String emrInstanceDomain,
//                            @JsonProperty("access_token") String accessToken) {
//    }

//    @JsonIgnoreProperties(ignoreUnknown = true)
//    record LinkTokenResponse(Boolean success, String token) {
//    }

//    @JsonIgnoreProperties(ignoreUnknown = true)
//    record ExchangeResponse(Boolean success, String token) {
//    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PatientsResponse(Boolean success, List<CobaltPatient> patients, Pagination pagination,
                            List<String> warnings) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Pagination(@JsonProperty("total_count") Long totalCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PhoneNumbers(String primary, String cell, String home, String work) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CobaltPatient(
            String id,
            @JsonProperty("ehr_id") String ehrId,
            String mrn,
            @JsonProperty("first_name") String firstName,
            @JsonProperty("middle_name") String middleName,
            @JsonProperty("last_name") String lastName,
            String dob,
            String sex,
            String email,
            String phone,
            @JsonProperty("cell_phone") String cellPhone,
            @JsonProperty("phone_numbers") PhoneNumbers phoneNumbers,
            @JsonProperty("address_street") String addressStreet,
            @JsonProperty("address_city") String addressCity,
            @JsonProperty("address_state") String addressState,
            @JsonProperty("address_zip") String addressZip,
            String status,
            @JsonProperty("inactivated_at") String inactivatedAt) {
    }
}
