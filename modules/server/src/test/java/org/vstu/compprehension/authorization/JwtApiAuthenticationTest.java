package org.vstu.compprehension.authorization;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;
import org.vstu.compprehension.common.RsaKeyHelper;
import org.vstu.compprehension.data.user.UserAccountUpdateData;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;
import org.vstu.compprehension.repositories.data.UserDataRepository;
import org.vstu.compprehension.repositories.entity.UserRepository;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.HttpHeaders.SET_COOKIE;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_HTML;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.vstu.compprehension.infrastructure.IntegrationTestSecurityConfig.OIDC_CLIENT_ID;
import static org.vstu.compprehension.infrastructure.IntegrationTestSecurityConfig.OIDC_REGISTRATION_ID;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "test.auth-stubs.enabled=false")
@Transactional
class JwtApiAuthenticationTest extends AbstractIntegrationTest {
    private static final String WHOAMI = "/api/users/whoami";
    private static final String AUDIENCE = "integration-api";
    private static final String ALTERNATE_AUDIENCE = "integration-api-alternate";
    private static final String ISSUER_PATH = "/oidc";
    private static final String SUBJECT = "api-user";
    private static final String EMAIL = "api-user@test.local";
    private static final RSAKey OIDC_SIGNING_KEY = generateKey();
    private static final String LTI_CLAIM_PREFIX = "https://purl.imsglobal.org/spec/lti/claim/";

    private static HttpServer oidcProvider;
    private static String issuer;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private UserDataRepository users;
    @Autowired private UserRepository userRepository;
    @Value("${test.lti.platform-private-key-pkcs8-base64}") private String ltiPrivateKey;
    @LocalServerPort private int port;

    private MockMvc mvc;

    @DynamicPropertySource
    static void jwtProperties(@NotNull DynamicPropertyRegistry registry) throws IOException {
        oidcProvider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + oidcProvider.getAddress().getPort() + ISSUER_PATH;
        oidcProvider.createContext(ISSUER_PATH + "/.well-known/openid-configuration", exchange ->
                sendJson(exchange, "{\"issuer\":\"%s\",\"jwks_uri\":\"%s/jwks\"}".formatted(issuer, issuer)));
        oidcProvider.createContext(ISSUER_PATH + "/jwks", exchange ->
                sendJson(exchange, new JWKSet(OIDC_SIGNING_KEY.toPublicJWK()).toString()));
        oidcProvider.start();
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuer);
        registry.add("spring.security.oauth2.resourceserver.jwt.audiences[0]", () -> AUDIENCE);
        registry.add("spring.security.oauth2.resourceserver.jwt.audiences[1]", () -> ALTERNATE_AUDIENCE);
    }

    @AfterAll
    static void stopOidcProvider() {
        if (oidcProvider != null) {
            oidcProvider.stop(0);
        }
    }

    @BeforeEach
    void setUpMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
    }

    /** Cookie и access token одного пользователя открывают один профиль, а Bearer не создаёт сессию. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"JWT", "at+jwt", "application/at+jwt"})
    void cookieAndAccessTokenOpenTheSameAccount(@Nullable String tokenType) throws Exception {
        // Arrange.
        // Создать существующий IdP-аккаунт (createExistingAccount) и подписать access token с JOSE-типом tokenType (signBearerToken).
        long userId = createExistingAccount();
        String bearer = signBearerToken(accessClaims(), OIDC_SIGNING_KEY, tokenType);

        // Act.
        // Выполнить два GET WHOAMI: с браузерной сессией oidcSession() и отдельно с заголовком AUTHORIZATION (без сессии).
        var cookieResult = mvc.perform(get(WHOAMI).session(oidcSession()));
        var bearerResult = mvc.perform(get(WHOAMI).header(AUTHORIZATION, bearer));

        // Assert.
        // Оба ответа 200 OK с $.id == userId; у Bearer-ответа $.email == EMAIL и getRequest().getSession(false) == null.
        cookieResult.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(userId));
        var request = bearerResult.andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andReturn().getRequest();
        assertNull(request.getSession(false));
    }

    /** Внешний клиент получает ответ API без сессионной cookie. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void httpAccessTokenRequestDoesNotCreateSessionCookie() throws Exception {
        // Arrange.
        // Создать существующий аккаунт и собрать реальный HTTP-запрос (HttpClient) на http://127.0.0.1:<port>/api/users/whoami
        // с валидным Bearer-токеном (signAccessToken(accessClaims())).
        // Так как транзакция отключена, удалить созданного пользователя в блоке finally через userRepository.deleteById(userId).
        long userId = createExistingAccount();
        try (var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + WHOAMI))
                    .header(AUTHORIZATION, signAccessToken(accessClaims())).build();

            // Act.
            // Отправить запрос через HttpClient (тело ответа можно отбросить через BodyHandlers.discarding()).
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());

            // Assert.
            // Статус ответа 200 и список заголовков Set-Cookie пуст.
            assertEquals(200, response.statusCode());
            assertTrue(response.headers().allValues(SET_COOKIE).isEmpty());
        } finally {
            userRepository.deleteById(userId);
        }
    }

    /** Токена для одной из настроенных аудиторий достаточно для доступа к API. */
    @Test
    void accessTokenForAlternateAudienceOpensAccount() throws Exception {
        // Arrange.
        long userId = createExistingAccount();
        String bearer = signAccessToken(accessClaims().audience(ALTERNATE_AUDIENCE));

        // Act.
        var result = mvc.perform(get(WHOAMI).header(AUTHORIZATION, bearer));

        // Assert.
        result.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(userId));
    }

    /** Смена языка через API сохраняется в БД и видна уже открытой браузерной сессии. */
    @Test
    void accessTokenCanUpdateOwnLanguage() throws Exception {
        // Arrange.
        createExistingAccount();
        var session = oidcSession();
        mvc.perform(get(WHOAMI).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value("EN"));
        String bearer = signAccessToken(accessClaims());

        // Act.
        var change = mvc.perform(post("/api/users/language").header(AUTHORIZATION, bearer)
                .contentType(APPLICATION_JSON).content("{\"language\":\"pl\"}"));

        // Assert.
        change.andExpect(status().isOk()).andExpect(content().string("PL"));
        assertNull(change.andReturn().getRequest().getSession(false));
        mvc.perform(get(WHOAMI).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value("PL"));
    }

    /** Группы из access token не дают прав на редактирование курса. */
    @Test
    void accessTokenGroupsClaimDoesNotGrantCoursePermissions() throws Exception {
        // Arrange.
        createExistingAccount();
        String bearer = signAccessToken(accessClaims().claim("groups", List.of("Administrator")));

        // Act.
        var result = mvc.perform(post("/api/course/exercise/add").header(AUTHORIZATION, bearer)
                .param("exerciseId", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID))
                .param("courseId", String.valueOf(TestData.Courses.MAIN_ID)));

        // Assert.
        result.andExpect(status().isForbidden());
    }

    /** После смены языка в браузере тот же сеанс показывает новый язык на следующем запросе. */
    @Test
    void cookieSessionReflectsLanguageChangeOnNextRequest() throws Exception {
        // Arrange.
        // Создать существующий аккаунт, открыть сессию oidcSession() и выполнить GET WHOAMI (проверить 200 OK и $.language == "EN").
        createExistingAccount();
        var session = oidcSession();
        mvc.perform(get(WHOAMI).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value("EN"));

        // Act.
        // Выполнить POST /api/users/language в этой же сессии с Content-Type application/json и телом {"language":"pl"}.
        var change = mvc.perform(post("/api/users/language").session(session)
                .contentType(APPLICATION_JSON).content("{\"language\":\"pl\"}"));

        // Assert.
        // Ответ 200 OK с телом "PL"; следующий GET WHOAMI в той же сессии возвращает 200 OK и $.language == "PL".
        change.andExpect(status().isOk()).andExpect(content().string("PL"));
        mvc.perform(get(WHOAMI).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value("PL"));
    }

    /** Запрос с неподходящим Bearer отклоняется даже при действующей cookie. */
    @ParameterizedTest
    @EnumSource(InvalidToken.class)
    void invalidAccessTokenNeverFallsBackToCookie(InvalidToken invalidToken) throws Exception {
        // Arrange.
        // Создать существующий аккаунт и валидную сессию oidcSession().
        createExistingAccount();
        var cookie = oidcSession();
        var claims = accessClaims();
        String bearer = switch (invalidToken) {
            case WRONG_AUDIENCE -> signAccessToken(claims.audience("another-api"));
            case EXPIRED -> signAccessToken(claims.issueTime(Date.from(Instant.now().minusSeconds(600)))
                    .expirationTime(Date.from(Instant.now().minusSeconds(300))));
            case MALFORMED_HEADER -> "Bearer";
            // Аккаунт для чужого issuer создаётся, чтобы отказ обеспечивал именно JwtIssuerValidator, а не поиск аккаунта.
            case WRONG_ISSUER -> {
                users.createIdpUser(issuer + "-other", SUBJECT,
                        new UserAccountUpdateData(EMAIL, "API User", Language.ENGLISH));
                yield signAccessToken(claims.issuer(issuer + "-other"));
            }
            case MISSING_EXP -> signAccessToken(claims.expirationTime(null));
            case MISSING_SUB -> signAccessToken(claims.subject(null));
            case ID_TOKEN -> signBearerToken(claims.audience(OIDC_CLIENT_ID), OIDC_SIGNING_KEY, "JWT");
            case WRONG_JWT_TYPE -> signBearerToken(claims, OIDC_SIGNING_KEY, "dpop+jwt");
            case WRONG_SIGNATURE -> signBearerToken(claims, generateKey(), null);
        };

        // Act.
        // Выполнить GET WHOAMI одновременно с валидной cookie-сессией и невалидным заголовком AUTHORIZATION.
        var result = mvc.perform(get(WHOAMI).session(cookie).header(AUTHORIZATION, bearer));

        // Assert.
        // Ответ 401 Unauthorized, заголовок WWW-Authenticate начинается с "Bearer".
        // Повторный GET WHOAMI только с той же cookie-сессией возвращает 200 OK.
        result.andExpect(status().isUnauthorized()).andExpect(header().string(WWW_AUTHENTICATE, startsWith("Bearer")));
        mvc.perform(get(WHOAMI).session(cookie)).andExpect(status().isOk());
    }

    /** Токен нового пользователя с тем же email не открывает существующий аккаунт и не регистрирует новый. */
    @Test
    void accessTokenRequiresAnExistingSubject() throws Exception {
        // Arrange.
        createExistingAccount();
        String bearer = signAccessToken(accessClaims().subject("new-user").claim("email", EMAIL));

        // Act.
        var result = mvc.perform(get(WHOAMI).header(AUTHORIZATION, bearer));

        // Assert.
        result.andExpect(status().isUnauthorized());
        assertTrue(users.findByIdpIdentity(issuer, "new-user").isEmpty());
    }

    /** Запуск Moodle сохраняет свой профиль и LTI-контекст, даже если с той же cookie пришёл Bearer-запрос. */
    @Test
    void accessTokenDoesNotUseOrReplaceMoodleSession() throws Exception {
        // Arrange.
        long userId = createExistingAccount();
        String bearer = signAccessToken(accessClaims());
        var ltiSession = launchFromMoodle();

        // Act & Assert.
        // Bearer-запрос аутентифицирует API-пользователя и не трогает LTI-контекст сессии.
        mvc.perform(get(WHOAMI).session(ltiSession).header(AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.permissions.isLtiMode").value(false));
        mvc.perform(get(WHOAMI).session(ltiSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("moodle-user@test.local"))
                .andExpect(jsonPath("$.permissions.isLtiMode").value(true));
    }

    /** Access token даёт доступ только к API, а браузерный маршрут без сессии ведёт на вход. */
    @Test
    void accessTokenDoesNotOpenBrowserPages() throws Exception {
        // Arrange.
        createExistingAccount();
        String bearer = signAccessToken(accessClaims());

        // Act.
        var result = mvc.perform(get("/pages/courses").accept(TEXT_HTML).header(AUTHORIZATION, bearer));

        // Assert.
        result.andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/" + OIDC_REGISTRATION_ID));
    }

    /** Запрос к API без токена и без сессии получает 401, а не редирект на вход. */
    @Test
    void apiWithoutCredentialsReturnsUnauthorized() throws Exception {
        // Act.
        var result = mvc.perform(get(WHOAMI));

        // Assert.
        result.andExpect(status().isUnauthorized());
    }

    private enum InvalidToken {
        WRONG_ISSUER, WRONG_AUDIENCE, EXPIRED, MISSING_EXP, MISSING_SUB,
        ID_TOKEN, WRONG_JWT_TYPE, WRONG_SIGNATURE, MALFORMED_HEADER
    }

    private long createExistingAccount() {
        return users.createIdpUser(issuer, SUBJECT, new UserAccountUpdateData(EMAIL, "API User", Language.ENGLISH)).id();
    }

    private static MockHttpSession oidcSession() {
        var now = Instant.now();
        var token = new OidcIdToken("browser-id-token", now, now.plusSeconds(300),
                Map.of("iss", issuer, "sub", SUBJECT, "email", EMAIL, "name", "API User"));
        var principal = new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_Student")), token);
        var authentication = new OAuth2AuthenticationToken(principal, principal.getAuthorities(), OIDC_REGISTRATION_ID);
        var session = new MockHttpSession();
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(authentication));
        return session;
    }

    private MockHttpSession launchFromMoodle() throws Exception {
        String ltiIssuer = TestData.EducationResources.URL;
        String clientId = "test-client";
        var login = mvc.perform(post("/lti/login").param("iss", ltiIssuer).param("client_id", clientId)
                        .param("login_hint", "moodle-user").param("lti_message_hint", "message-hint")
                        .param("target_link_uri", "https://tool.test/lti/launch"))
                .andExpect(status().is3xxRedirection()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        var query = UriComponentsBuilder.fromUriString(login.getResponse().getRedirectedUrl()).build().getQueryParams();
        var claims = new JWTClaimsSet.Builder().issuer(ltiIssuer).audience(clientId).subject("moodle-user")
                .issueTime(Date.from(Instant.now())).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("nonce", query.getFirst("nonce")).claim("email", "moodle-user@test.local")
                .claim(LTI_CLAIM_PREFIX + "version", "1.3.0")
                .claim(LTI_CLAIM_PREFIX + "roles", List.of("http://purl.imsglobal.org/vocab/lis/v2/membership#Instructor"))
                .claim(LTI_CLAIM_PREFIX + "custom", Map.of("compph_page", "exercise-settings"));
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        token.sign(new RSASSASigner(RsaKeyHelper.parsePrivateKey(ltiPrivateKey)));
        mvc.perform(post("/lti/launch").session(session).param("state", query.getFirst("state"))
                        .param("id_token", token.serialize()))
                .andExpect(status().is3xxRedirection());
        return session;
    }

    private static JWTClaimsSet.Builder accessClaims() {
        var now = Instant.now();
        return new JWTClaimsSet.Builder().issuer(issuer).audience(AUDIENCE).subject(SUBJECT)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)));
    }

    private static @NotNull String signAccessToken(@NotNull JWTClaimsSet.Builder claims) throws Exception {
        return signBearerToken(claims, OIDC_SIGNING_KEY, null);
    }

    private static @NotNull String signBearerToken(@NotNull JWTClaimsSet.Builder claims, @NotNull RSAKey key,
                                                   @Nullable String tokenType) throws Exception {
        var header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(OIDC_SIGNING_KEY.getKeyID());
        if (tokenType != null) {
            header.type(new JOSEObjectType(tokenType));
        }
        var token = new SignedJWT(header.build(), claims.build());
        token.sign(new RSASSASigner(key));
        return "Bearer " + token.serialize();
    }

    private static RSAKey generateKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("oidc-signing-key").generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void sendJson(HttpExchange exchange, String json) throws IOException {
        try (exchange) {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
