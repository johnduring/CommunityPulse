package com.communitypulse.ingestion;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Converts HN HTML into bounded plain text. Tags are stripped before entities are decoded, so
 * escaped markup such as {@code &lt;script&gt;} survives only as inert text. The UI must still escape output.
 */
@Component
public class TextCleaner {

    private static final Pattern BLOCK_TAGS = Pattern.compile("(?i)</?(p|br|pre|li|ul|ol|blockquote)[^>]*>");
    private static final Pattern ANY_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\\s]]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final int maxLength;

    public TextCleaner(IngestionProperties properties) {
        this.maxLength = properties.maxTextLength();
    }

    public String clean(String html) {
        if (html == null) {
            return "";
        }
        String text = ANY_TAG.matcher(BLOCK_TAGS.matcher(html).replaceAll(" ")).replaceAll("");
        text = HtmlUtils.htmlUnescape(text);
        text = CONTROL_CHARS.matcher(text).replaceAll("");
        return truncate(WHITESPACE.matcher(text).replaceAll(" ").strip());
    }

    private String truncate(String text) {
        boolean fits = text.codePointCount(0, text.length()) <= maxLength;
        return fits ? text : text.substring(0, text.offsetByCodePoints(0, maxLength));
    }
}
