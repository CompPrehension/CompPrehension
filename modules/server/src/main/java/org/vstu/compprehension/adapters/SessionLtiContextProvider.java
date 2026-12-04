package org.vstu.compprehension.adapters;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.businesslogic.lti.LtiContext;
import org.vstu.compprehension.businesslogic.lti.LtiDeepLinkingContext;
import org.vstu.compprehension.services.LtiContextProvider;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class SessionLtiContextProvider implements LtiContextProvider {
    private final @NotNull LtiContextHolder sessionContext;
    private final @NotNull SecurityContextHolderStrategy securityContext;

    @Override
    public @NotNull Optional<LtiContext> getCurrentLtiContext() {
        // Обращение к session-scoped бину создаёт сессию, даже если LTI-контекст пуст.
        return usesBearerToken() ? Optional.empty() : sessionContext.getCurrentLtiContext();
    }

    @Override
    public @NotNull Optional<LtiDeepLinkingContext> getCurrentDeepLinkingContext() {
        return usesBearerToken() ? Optional.empty() : sessionContext.getCurrentDeepLinkingContext();
    }

    private boolean usesBearerToken() {
        return securityContext.getContext().getAuthentication() instanceof JwtAuthenticationToken;
    }
}
