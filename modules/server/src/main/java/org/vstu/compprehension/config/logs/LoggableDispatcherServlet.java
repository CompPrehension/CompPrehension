package org.vstu.compprehension.config.logs;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.log4j.Log4j2;
import org.apache.logging.log4j.ThreadContext;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.util.WebUtils;
import org.vstu.compprehension.services.UserDataService;
import org.vstu.compprehension.config.cache.CachedHttpServletRequest;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.UUID;
import java.util.stream.Collectors;

@Log4j2
public class LoggableDispatcherServlet extends DispatcherServlet {
    private final UserDataService userService;

    public LoggableDispatcherServlet(UserDataService userService) {
        this.userService = userService;
    }

    @Override
    protected void doDispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!(request instanceof CachedHttpServletRequest)) {
            request = new CachedHttpServletRequest(request);
        }
        if (!(response instanceof ContentCachingResponseWrapper)) {
            response = new ContentCachingResponseWrapper(response);
        }
        doDispatchInternal((CachedHttpServletRequest)request, (ContentCachingResponseWrapper)response);
    }

    private void doDispatchInternal(CachedHttpServletRequest request, ContentCachingResponseWrapper response) throws Exception {
        HandlerExecutionChain handler = getHandler(request);

        // bypass files
        var uri = request.getRequestURI();
        var isLogNeeded = !uri.endsWith(".html") && !uri.endsWith(".js") && !uri.endsWith(".css");
        var correlationId = isLogNeeded ? UUID.randomUUID().toString() : null;

        try {
            if (correlationId != null)
                logBeforeRequest(request, correlationId);
            super.doDispatch(request, response);
        } catch (Exception e) {
            var message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            if (correlationId != null) {
                log.error("error: {}", message, e);
                message += ". For additional info see logs. CorrelationId: " + correlationId;
            }
            response.sendError(500, message);
        } finally {
            if (isLogNeeded)
                logAfterRequest(request, response, handler);
            updateResponse(response);
        }
    }

    private void logBeforeRequest(CachedHttpServletRequest requestToCache, @NotNull String correlationId) {
        // init some request context variables
        ThreadContext.put("correlationId", correlationId);
        var session = requestToCache.getSession(false);
        if (session != null) {
            ThreadContext.put("sessionId", session.getId());
        }
        ThreadContext.put("userId", userService.tryGetCurrentUser()
                .map(u -> String.valueOf(u.id())).orElse(null));

        var parameters = Collections.list(requestToCache.getParameterNames())
                .stream()
                .collect(Collectors.toMap(parameterName -> parameterName, requestToCache::getParameterValues));

        log.info("Start processing request: path: '{}', method: '{}', params: {}, body: {}", requestToCache.getRequestURI(), requestToCache.getMethod(), parameters, getRequestBody(requestToCache));
    }

    private void logAfterRequest(HttpServletRequest requestToCache,  HttpServletResponse responseToCache, HandlerExecutionChain handler) {
        log.info("Finish processing request: path: '{}', status: {}", requestToCache.getRequestURI(), responseToCache.getStatus());
        //log.info("Response body: {}", getResponsePayload(responseToCache));

        // clear all request context variables
        ThreadContext.clearMap();
    }

    public static String getRequestBody(HttpServletRequest request) {

        StringBuilder stringBuilder = new StringBuilder();
        BufferedReader bufferedReader = null;

        try {
            InputStream inputStream = request.getInputStream();
            if (inputStream == null) {
                return "";
            }

            bufferedReader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
            char[] charBuffer = new char[128];
            int bytesRead = -1;
            while ((bytesRead = bufferedReader.read(charBuffer)) > 0) {
                stringBuilder.append(charBuffer, 0, bytesRead);
            }
        } catch (IOException ex) {
            log.error("exception on translation request body", ex);
            return "exception on translation request body";
        } finally {
            if (bufferedReader != null) {
                try {
                    bufferedReader.close();
                } catch (IOException ex) {
                    log.error("exception on translation request body", ex);
                    return "exception on translation request body";
                }
            }
        }

        return stringBuilder.toString();
    }


    private String getResponsePayload(HttpServletResponse response) {
        ContentCachingResponseWrapper wrapper = WebUtils.getNativeResponse(response, ContentCachingResponseWrapper.class);
        if (wrapper != null) {

            byte[] buf = wrapper.getContentAsByteArray();
            if (buf.length > 0) {
                int length = Math.min(buf.length, 5120);
                try {
                    return new String(buf, 0, length, wrapper.getCharacterEncoding());
                }
                catch (UnsupportedEncodingException ex) {
                    // NOOP
                }
            }
        }
        return "[unknown]";
    }

    private void updateResponse(HttpServletResponse response) throws IOException {
        ContentCachingResponseWrapper responseWrapper = WebUtils.getNativeResponse(response, ContentCachingResponseWrapper.class);
        responseWrapper.copyBodyToResponse();
    }
}
