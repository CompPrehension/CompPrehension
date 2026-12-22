package org.vstu.compprehension.adapters;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.authorization.TestLtiContextProvider;
import org.vstu.compprehension.data.user.UserAccountData;
import org.vstu.compprehension.data.user.UserData;
import org.vstu.compprehension.enums.EducationResourceTrustStatus;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.frontend.AuthFrontendService;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;
import org.vstu.compprehension.mappers.Mapper;
import org.vstu.compprehension.repositories.data.ExternalSystemDataRepository;
import org.vstu.compprehension.repositories.data.UserDataRepository;
import org.vstu.compprehension.services.CourseDataService;
import org.vstu.compprehension.services.EducationResourceService;
import org.vstu.compprehension.services.LtiContextProvider;
import org.vstu.compprehension.services.RoleAssignmentService;

import java.time.Instant;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
class UserSignInTest extends AbstractIntegrationTest {

    private static final String OTHER_LMS_URL = "https://other-lms.test.local";
    private static final String IDP_ISSUER = "https://idp.test.local/realms/test";

    @Autowired private UserDataRepository users;
    @Autowired private EducationResourceService educationResourceService;
    @Autowired private ExternalSystemDataRepository externalSystems;
    @Autowired private LtiContextProvider ltiContextProvider;
    @Autowired private CourseDataService courseService;
    @Autowired private RoleAssignmentService roleAssignmentService;
    @Autowired private Mapper<UserAccountData, UserData> currentUserMapper;
    @Autowired private AuthFrontendService authService;

    private MockHttpServletRequest request;
    private UserServiceImpl signIn;

    @BeforeEach
    void createSignIn() {
        request = new MockHttpServletRequest();
        signIn = new UserServiceImpl(users, educationResourceService, ltiContextProvider,
                courseService, roleAssignmentService, currentUserMapper, request);
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
        TestLtiContextProvider.reset();
    }

    /** Одинаковый email в разных LMS не склеивает учётки: каждая LMS отвечает только за своих пользователей. */
    @Test
    void sameEmailFromTwoLmsGivesTwoUsers() {
        // Arrange.
        var otherLms = externalSystems.createEducationResourceIfAbsent(
                OTHER_LMS_URL, EducationResourceTrustStatus.TRUSTED);
        TestLtiContextProvider.launchedFromCourse(TestData.Courses.MAIN_EXTERNAL_ID);
        long fromMainLms = signInFromLti("7", "teacher@vstu.ru").id();
        TestLtiContextProvider.launchedFromLms(otherLms.id(), "other-lms-course");

        // Act.
        long fromOtherLms = signInFromLti("7", "teacher@vstu.ru").id();

        // Assert.
        assertNotEquals(fromMainLms, fromOtherLms);
    }

    /** LMS не может выдать своего пользователя за админа системы, подставив его email. */
    @Test
    void ltiLaunchWithAdminEmailDoesNotGetAdminAccount() {
        // Arrange.
        TestLtiContextProvider.launchedFromCourse(TestData.Courses.MAIN_EXTERNAL_ID);

        // Act.
        long userId = signInFromLti("8", "global-admin@test.local").id();

        // Assert.
        assertNotEquals(TestData.Users.ADMIN_ID, userId);
        assertFalse(authService.canRegisterLms(userId));
    }

    /** Повторный запуск из той же LMS находит ту же учётку, даже если в LMS сменили email. */
    @Test
    void repeatedLtiLaunchFindsSameUserWithNewEmail() {
        // Arrange.
        TestLtiContextProvider.launchedFromCourse(TestData.Courses.MAIN_EXTERNAL_ID);
        long firstLaunch = signInFromLti("9", "old@vstu.ru").id();

        // Act.
        var secondLaunch = signInFromLti("9", "new@vstu.ru");

        // Assert.
        assertEquals(firstLaunch, secondLaunch.id());
        assertEquals("new@vstu.ru", secondLaunch.email());
    }

    /** Вход на сайт и запуск из LMS с тем же email — разные учётки. */
    @Test
    void idpAndLtiWithSameEmailAreDifferentUsers() {
        // Arrange.
        long fromIdp = signInFromIdp(IDP_ISSUER, "idp-subject", "teacher@vstu.ru").id();
        TestLtiContextProvider.launchedFromCourse(TestData.Courses.MAIN_EXTERNAL_ID);

        // Act.
        long fromLti = signInFromLti("10", "teacher@vstu.ru").id();

        // Assert.
        assertNotEquals(fromIdp, fromLti);
    }

    /** Повторный вход на сайт находит ту же учётку, даже если сменился email. */
    @Test
    void repeatedIdpSignInFindsSameUser() {
        // Arrange.
        long firstSignIn = signInFromIdp(IDP_ISSUER, "idp-subject", "old@vstu.ru").id();

        // Act.
        var secondSignIn = signInFromIdp(IDP_ISSUER, "idp-subject", "new@vstu.ru");

        // Assert.
        assertEquals(firstSignIn, secondSignIn.id());
        assertEquals("new@vstu.ru", secondSignIn.email());
    }

    /** При запуске из LMS с неподдерживаемой локалью студент получает английский интерфейс. */
    @Test
    void ltiLaunchWithUnsupportedLocaleUsesEnglish() {
        // Arrange.
        TestLtiContextProvider.launchedFromCourse(TestData.Courses.MAIN_EXTERNAL_ID);
        var token = ltiToken("11", "student@vstu.ru")
                .claim("https://purl.imsglobal.org/spec/lti/claim/launch_presentation", Map.of("locale", "pl-PL"))
                .build();

        // Act.
        var student = signInWith(token, "ROLE_Learner");

        // Assert.
        assertEquals(Language.ENGLISH, student.language());
    }

    private UserData signInFromLti(String subject, String email) {
        return signInWith(ltiToken(subject, email).build(), "ROLE_Learner");
    }

    private static @NotNull OidcIdToken.Builder ltiToken(@NotNull String subject, @NotNull String email) {
        return OidcIdToken.withTokenValue("lti-token")
                .subject(subject)
                .claim("email", email)
                .claim("https://purl.imsglobal.org/spec/lti/claim/version", "1.3.0")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60));
    }

    /** Id пользователя уникален только в пределах провайдера: другой провайдер с тем же id — другая учётка. */
    @Test
    void sameSubjectFromAnotherIdpGivesAnotherUser() {
        // Arrange.
        long fromFirstIdp = signInFromIdp(IDP_ISSUER, "idp-subject", "teacher@vstu.ru").id();

        // Act.
        long fromSecondIdp = signInFromIdp("https://idp.test.local/realms/other", "idp-subject", "teacher@vstu.ru").id();

        // Assert.
        assertNotEquals(fromFirstIdp, fromSecondIdp);
    }

    /** Анонимный запрос не создаёт HTTP-сессию при попытке получить текущего пользователя. */
    @Test
    void anonymousAccessDoesNotCreateSession() {
        // Arrange.
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", java.util.List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        // Act.
        var currentUser = signIn.tryGetCurrentUser();

        // Assert.
        assertTrue(currentUser.isEmpty());
        assertNull(request.getSession(false));
    }

    private UserData signInFromIdp(String issuer, String subject, String email) {
        return signInWith(OidcIdToken.withTokenValue("idp-token")
                .issuer(issuer)
                .subject(subject)
                .claim("email", email)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build(), "ROLE_Student");
    }

    private UserData signInWith(OidcIdToken token, String... roles) {
        var authorities = Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList();
        var user = new DefaultOidcUser(authorities, token);
        SecurityContextHolder.getContext().setAuthentication(new OAuth2AuthenticationToken(user, authorities, "test"));
        return signIn.getCurrentUser();
    }
}
