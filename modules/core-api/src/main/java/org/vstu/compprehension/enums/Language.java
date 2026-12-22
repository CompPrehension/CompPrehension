package org.vstu.compprehension.enums;

import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.common.StringHelper;

import java.util.Locale;

@Log4j2
public enum Language {
    RUSSIAN,
    ENGLISH;

    public static Language fromString(String input) {
        if (StringHelper.startsWithIgnoreCase(input, "ru")) {
            return Language.RUSSIAN;
        }
        if (StringHelper.startsWithIgnoreCase(input, "en")) {
            return Language.ENGLISH;
        }

        log.warn("Couldn't recognize language '{}'. Using default instead (ENGLISH)", input);
        return Language.ENGLISH;
    }

    public static @NotNull Locale getLocale(@Nullable Language language) {
        if (language == null) {
            log.warn("Couldn't map language '{}' to locale. Using default instead (ENGLISH)", language);
            return Locale.ENGLISH;
        }

        return switch (language) {
            case ENGLISH -> Locale.ENGLISH;
            case RUSSIAN -> Locale.of("ru", "RU");
        };
    }

    public String toLocaleString() {
        return getLocale(this).getLanguage().toUpperCase();
    }

    public Locale toLocale() {
        return getLocale(this);
    }
}
