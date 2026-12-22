package org.vstu.compprehension.businesslogic;

import lombok.Getter;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.enums.Language;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Getter
public class Explanation {

    /**
     * Type of explanation
     */
    public enum Type {
        HINT,
        ERROR
    }


    private final Type type;
    @Setter private boolean muted;
    private SequencedSet<Explanation> children = new LinkedHashSet<>();

    @Setter private @NotNull HyperText rawMessage;

    @Setter private String currentKnowledgeName;

    public Explanation(Type t, @NotNull String message) {
        this(t, new HyperText(message));
    }

    public Explanation(Type t, @NotNull HyperText message) {
        this.type = t;
        this.rawMessage = message;
    }

    public Explanation(Type t, @NotNull String message, List<Explanation> children) {
        this(t, new HyperText(message), children);
    }

    public Explanation(Type t, @NotNull HyperText message, List<Explanation> children) {
        this.type = t;
        this.rawMessage = message;
        this.children = new LinkedHashSet<>(children);
    }

    public static Explanation empty(Type t) {
        return new Explanation(t, "");
    }

    public boolean isEmpty() {
        return rawMessage.getText().isEmpty() && children.isEmpty();
    }

    public @NotNull Collection<Explanation> splitMessages() {
        return rawMessage.isEmpty() ? children : List.of(this);
    }

    public boolean containsAggregated() {
        return !children.isEmpty();
    }

    public static Explanation aggregate(Type t, List<Explanation> explanationList) {
        return new Explanation(t, "", explanationList);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Explanation that)) return false;
        return Objects.equals(rawMessage, that.rawMessage) && type == that.type && Objects.equals(children, that.children) && Objects.equals(currentKnowledgeName, that.currentKnowledgeName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(rawMessage, type, children, currentKnowledgeName);
    }

    public Set<String> getKnowledgeNames() {
        return Stream.concat(
                Stream.ofNullable(currentKnowledgeName)
                        .flatMap(name -> name.indexOf(';') < 0 ? Stream.of(name) : Arrays.stream(name.split(";")))
                        .map(String::trim).filter(name -> !name.isEmpty()),
                children.stream().map(Explanation::getKnowledgeNames).flatMap(Set<String>::stream)
        ).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    public HyperText toHyperText(Language lang) {
        return toHyperText(lang, false);
    }

    public HyperText toHyperText(Language lang, boolean collapse) {
        if (children.isEmpty()) {
            return new HyperText(rawMessage.getText());
        } else if (children.size() == 1 && rawMessage.getText().isEmpty()) {
            return children.getFirst().toHyperText(lang, collapse);
        } else {
            return recursiveBuildHyperText(lang, collapse, this);
        }
    }

    /**
     * Получить общий префикс для сообщений объяснений из списка
     * @param explanations список объяснений
     * @param defaultVal значение префикса, если ничего не совпало
     * @return общий префикс
     */
    public static String getCommonPrefix(Collection<Explanation> explanations, String defaultVal) {
        List<String> texts = explanations.stream()
                .map(Explanation::getRawMessage).map(HyperText::getText)
                .filter(x -> !x.startsWith("<i>"))  // отфильтровать агрегационные "влияет ..." (выделены курсивом)
                .toList();
        String commonChildrenPrefix = StringUtils.getCommonPrefix(texts.toArray(String[]::new));
        if (commonChildrenPrefix.isEmpty()) {
            return defaultVal;
        }

        // Сделать позицию обрезки более адекватной для человека...
        // Остановиться после слова-маркера начала под-фразы или после знака препинания.
        String[] stopWords = {"because", "что", ",", ";", };
        for (String stopWord : stopWords) {
            if (commonChildrenPrefix.lastIndexOf(stopWord) != -1) {
                int cutPos = commonChildrenPrefix.lastIndexOf(stopWord) + stopWord.length();
                commonChildrenPrefix = commonChildrenPrefix.substring(0, cutPos) + " ";
                break;
            }
        }

        // Проверить, что точка обрезки не лежит внутри фрагмента кода <code>...</code>.
        int lastCodeOpen = commonChildrenPrefix.lastIndexOf("<code>");
        int lastCodeClose = commonChildrenPrefix.lastIndexOf("</code>");
        if (lastCodeOpen != -1 && (lastCodeClose == -1 || lastCodeClose < lastCodeOpen)) {
            // Закрытие фрагмента кода обрезано, выйдем за его пределы.
            int cutPos = Math.max(0, lastCodeOpen - 1);  // Минус один пробел слева от кода.
            commonChildrenPrefix = commonChildrenPrefix.substring(0, cutPos) + " ";
        }

        // Общая первая буква ещё не граница слова: «В» нельзя отрезать от «Выполнение».
        commonChildrenPrefix = cutToWordBoundary(commonChildrenPrefix, texts);
        if (commonChildrenPrefix.isBlank()) {
            return defaultVal;
        }
        return commonChildrenPrefix;
    }

    private static @NotNull String cutToWordBoundary(@NotNull String prefix, @NotNull List<String> texts) {
        while (!prefix.isEmpty() && !endsAtWordBoundary(prefix, texts)) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix;
    }

    private static boolean endsAtWordBoundary(@NotNull String prefix, @NotNull List<String> texts) {
        if (!Character.isLetterOrDigit(prefix.charAt(prefix.length() - 1))) {
            return true;
        }
        int end = prefix.length();
        for (String text : texts) {
            if (end < text.length() && Character.isLetterOrDigit(text.charAt(end))) {
                return false;
            }
        }
        return true;
    }

    private HyperText recursiveBuildHyperText(Language lang, boolean collapse, Explanation parent) {
        String commonChildrenPrefix = getCommonPrefix(children, "");
        String headerText = StringUtils.removeEnd(commonChildrenPrefix.trim(), ",");
        StringBuilder details = new StringBuilder(String.format("<details class=\"rounded\" %s>", collapse ? "" : "open"));
        String headerPrefix = headerText;
        if (!headerText.isEmpty() && rawMessage.getText().trim().startsWith(headerText)) {
            headerPrefix = "";
        }
        if (!rawMessage.getText().isEmpty() && !headerPrefix.isEmpty() &&
                rawMessage.getText().charAt(0) != ':') {
            headerPrefix = headerPrefix.concat(" ");
        }
        details.append("<summary>")
                .append(headerPrefix.concat(rawMessage.getText().trim()))
                .append("</summary>");

        details.append("<ul>");
        for (Explanation child : children) {
            if (child.isMuted()) {
                continue;
            }
            HyperText ht = child.toHyperText(lang, collapse);
            details.append("<li class=\"p-1\">").append(stripLeadingPrefix(ht.getText(), commonChildrenPrefix)).append("</li>");
        }
        details.append("</ul>");

        details.append("</details>");
        return new HyperText(details);
    }

    private static @NotNull String stripLeadingPrefix(@NotNull String text, @NotNull String prefix) {
        if (prefix.isEmpty()) {
            return text;
        }
        if (text.startsWith(prefix)) {
            return text.substring(prefix.length());
        }
        String summary = "<summary>" + prefix;
        int at = text.indexOf(summary);
        if (at >= 0) {
            return text.substring(0, at + "<summary>".length()) + text.substring(at + summary.length());
        }
        return text;
    }

    public HyperText toHyperTextWithoutCommonPrefix(Language lang) {
        return toHyperTextWithoutCommonPrefix(lang, false);
    }

    public HyperText toHyperTextWithoutCommonPrefix(Language lang, boolean collapse) {
        if (children.isEmpty()) {
            return new HyperText(rawMessage.getText());
        } else if (children.size() == 1 && rawMessage.getText().isEmpty()) {
            return children.getFirst().toHyperTextWithoutCommonPrefix(lang, collapse);
        } else {
            return recursiveBuildHyperTextWithoutCommonPrefix(lang, collapse, this);
        }
    }

    private HyperText recursiveBuildHyperTextWithoutCommonPrefix(Language lang, boolean collapse, Explanation parent) {
        StringBuilder details = new StringBuilder(String.format("<details class=\"rounded\" %s>", collapse ? "" : "open"));
        details.append("<summary>")
                .append(parent.getRawMessage())
                .append("</summary>");
        details.append("<ul>");
        for (Explanation child : children) {
            HyperText ht = child.toHyperTextWithoutCommonPrefix(lang, collapse);
            details.append("<li class=\"p-1\">").append(ht.getText()).append("</li>");
        }
        details.append("</ul>");
        details.append("</details>");
        return new HyperText(details);
    }

    public void muteDeniedSkills(@NotNull Collection<String> deniedSkills) {
        if (deniedSkills.isEmpty()) {
            return;
        }
        Set<String> denied = new HashSet<>(deniedSkills);
        muteDeniedLeaves(denied);
        if (allLeavesMuted()) {
            removeAllMute();
        }
    }

    private boolean allLeavesMuted() {
        return children.isEmpty() ? muted : children.stream().allMatch(Explanation::allLeavesMuted);
    }

    private void muteDeniedLeaves(Set<String> deniedSkills) {
        if (children.isEmpty()) {
            if (!Collections.disjoint(getKnowledgeNames(), deniedSkills)) {
                setMuted(true);
            }
            return;
        }
        for (Explanation child : children) {
            child.muteDeniedLeaves(deniedSkills);
        }
    }

    public void removeAllMute() {
        setMuted(false);
        for (Explanation child : children) {
            child.removeAllMute();
        }
    }
}
