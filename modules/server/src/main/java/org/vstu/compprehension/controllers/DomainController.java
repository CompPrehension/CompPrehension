package org.vstu.compprehension.controllers;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.DigestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.vstu.compprehension.frontend.ReferenceTableFrontendService;

import java.nio.charset.StandardCharsets;

@RestController
@RequiredArgsConstructor
public class DomainController {
    private static final @NotNull MediaType CSS = new MediaType("text", "css", StandardCharsets.UTF_8);
    private final @NotNull ReferenceTableFrontendService referenceData;

    @GetMapping("/api/domains/{domainId}/question-style")
    public @NotNull ResponseEntity<byte[]> getQuestionStyle(@PathVariable @NotNull String domainId) {
        var style = referenceData.findQuestionStyle(domainId);
        if (style == null) {
            return ResponseEntity.notFound().build();
        }
        var css = style.getBytes(StandardCharsets.UTF_8);
        // URL постоянный. При совпадении If-None-Match Spring вернёт 304 без тела ответа.
        return ResponseEntity.ok()
                .contentType(CSS)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(DigestUtils.md5DigestAsHex(css))
                .body(css);
    }
}
