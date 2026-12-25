package id.situs.fkorea;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The subtitles of one episode in one language, as the server sends them (WebVTT). */
public class Subtitles {
    private static final String TIME = "(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})";
    private static final Pattern TIMES = Pattern.compile("\\s*" + TIME + "\\s*-->\\s*" + TIME + ".*");

    private static class Cue {
        int start, end;
        String text;
    }

    private final List<Cue> cues = new ArrayList<>();

    public Subtitles(String vtt) {
        for (String block : vtt.replace("\r", "").split("\n[ \t]*\n+")) {
            String[] lines = block.split("\n");
            for (int i = 0; i < lines.length; i++) {
                Matcher m = TIMES.matcher(lines[i]);
                if (!m.matches()) continue;
                StringBuilder words = new StringBuilder();
                for (int j = i + 1; j < lines.length; j++) words.append(j > i + 1 ? "\n" : "").append(lines[j].trim());
                Cue c = new Cue();
                c.start = millis(m, 1);
                c.end = millis(m, 5);
                c.text = plain(words.toString());
                if (!c.text.isEmpty()) cues.add(c);
                break;
            }
        }
    }

    /** What to show at this moment, or an empty text. */
    public String at(int ms) {
        StringBuilder now = new StringBuilder();
        for (Cue c : cues) if (ms >= c.start && ms < c.end) now.append(now.length() > 0 ? "\n" : "").append(c.text);
        return now.toString();
    }

    /** "en" is "English". */
    public static String language(String code) {
        String name = Locale.forLanguageTag(code).getDisplayName(Locale.ENGLISH);
        return name.isEmpty() ? code : name;
    }

    private static int millis(Matcher m, int first) {
        int hours = m.group(first) == null ? 0 : Integer.parseInt(m.group(first));
        return ((hours * 60 + Integer.parseInt(m.group(first + 1))) * 60 + Integer.parseInt(m.group(first + 2))) * 1000
                + Integer.parseInt(m.group(first + 3));
    }

    private static String plain(String text) {
        return text.replaceAll("<[^>]*>", "").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&amp;", "&").trim();
    }
}
