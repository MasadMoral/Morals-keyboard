package com.moral.keyboard;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Avro Phonetic (Banglish -> Bangla) transliteration.
 * Ported from avro.py (MIT OR Apache-2.0, https://github.com/hitblast/avro.py),
 * which implements the Avro Phonetic scheme. Grammar lives in assets/avro_grammar.json.
 */
public class AvroParser {

    static class RuleMatch { String type, scope, value; }
    static class Rule { List<RuleMatch> matches = new ArrayList<>(); String replace; }
    static class Pattern {
        String find, replace;
        List<Rule> rules; // null = non-rule pattern
    }

    private final List<Pattern> nonRule = new ArrayList<>();
    private final List<Pattern> rulePatterns = new ArrayList<>();
    private final Set<Character> vowels = new HashSet<>();
    private final Set<Character> consonants = new HashSet<>();
    private final Set<Character> caseSensitive = new HashSet<>();
    // exceptions: english word (lowercase) -> bangla, longest first
    private final List<String[]> exceptions = new ArrayList<>();

    public AvroParser(Context ctx) throws Exception {
        String json;
        try (InputStream in = ctx.getAssets().open("avro_grammar.json")) {
            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            json = sb.toString();
        }
        JSONObject root = new JSONObject(json);
        for (char c : root.getString("vowel").toCharArray()) vowels.add(c);
        for (char c : root.getString("consonant").toCharArray()) consonants.add(c);
        for (char c : root.getString("casesensitive").toCharArray()) caseSensitive.add(c);

        JSONArray pats = root.getJSONArray("patterns");
        for (int i = 0; i < pats.length(); i++) {
            JSONObject p = pats.getJSONObject(i);
            if (!p.has("find") || p.isNull("find")) continue; // reverse-only entries
            Pattern pat = new Pattern();
            pat.find = p.getString("find");
            pat.replace = p.optString("replace", "");
            if (p.has("rules")) {
                pat.rules = new ArrayList<>();
                JSONArray rules = p.getJSONArray("rules");
                for (int r = 0; r < rules.length(); r++) {
                    JSONObject ro = rules.getJSONObject(r);
                    Rule rule = new Rule();
                    rule.replace = ro.optString("replace", "");
                    JSONArray ms = ro.getJSONArray("matches");
                    for (int m = 0; m < ms.length(); m++) {
                        JSONObject mo = ms.getJSONObject(m);
                        RuleMatch rm = new RuleMatch();
                        rm.type = mo.optString("type", null);
                        rm.scope = mo.optString("scope", null);
                        rm.value = mo.has("value") && !mo.isNull("value") ? mo.getString("value") : null;
                        rule.matches.add(rm);
                    }
                    pat.rules.add(rule);
                }
                rulePatterns.add(pat);
            } else {
                nonRule.add(pat);
            }
        }
        JSONObject exc = root.optJSONObject("exceptions");
        if (exc != null) {
            Iterator<String> keys = exc.keys();
            while (keys.hasNext()) {
                String bangla = keys.next();
                String english = exc.getString(bangla);
                exceptions.add(new String[]{english.toLowerCase(), bangla});
            }
            Collections.sort(exceptions, new Comparator<String[]>() {
                public int compare(String[] a, String[] b) { return b[0].length() - a[0].length(); }
            });
        }
    }

    private boolean isVowel(char c) { return vowels.contains(Character.toLowerCase(c)); }
    private boolean isConsonant(char c) { return consonants.contains(Character.toLowerCase(c)); }
    private boolean isPunctuation(char c) { return !isVowel(c) && !isConsonant(c); }

    private String fixCase(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            sb.append(caseSensitive.contains(Character.toLowerCase(c)) ? c : Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** Convert one roman (Banglish) word / fragment to Bangla. */
    public String parse(String text) {
        if (text == null || text.isEmpty()) return "";
        String fixed = fixCase(text);
        // exception words (e.g. Bangladesh -> বাংলাদেশ), longest first
        String marked = fixed;
        for (String[] e : exceptions) {
            marked = replaceIgnoreCase(marked, e[0], "<rm>" + e[1] + "</rm>");
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < marked.length()) {
            if (marked.startsWith("<rm>", i)) {
                int end = marked.indexOf("</rm>", i);
                if (end >= 0) {
                    out.append(marked, i + 4, end);
                    i = end + 5;
                    continue;
                }
            }
            int next = marked.indexOf("<rm>", i);
            if (next < 0) next = marked.length();
            out.append(parsePlain(marked.substring(i, next)));
            i = next;
        }
        return out.toString();
    }

    private String replaceIgnoreCase(String text, String needle, String replacement) {
        if (needle.isEmpty()) return text;
        String lower = text.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int idx = 0;
        while (true) {
            int found = lower.indexOf(needle, idx);
            if (found < 0) { sb.append(text.substring(idx)); break; }
            sb.append(text, idx, found).append(replacement);
            idx = found + needle.length();
        }
        return sb.toString();
    }

    private String parsePlain(String fixed) {
        StringBuilder out = new StringBuilder();
        int curEnd = 0;
        for (int cur = 0; cur < fixed.length(); cur++) {
            char c = fixed.charAt(cur);
            if (c >= 128) { out.append(c); curEnd = cur + 1; continue; }
            if (cur < curEnd) continue;
            Pattern p = firstMatch(nonRule, fixed, cur);
            if (p != null) {
                out.append(p.replace);
                curEnd = cur + p.find.length();
                continue;
            }
            Pattern rp = firstMatch(rulePatterns, fixed, cur);
            if (rp != null) {
                curEnd = cur + rp.find.length();
                String replaced = processRules(rp.rules, fixed, cur, curEnd);
                out.append(replaced != null && !replaced.isEmpty() ? replaced : rp.replace);
                continue;
            }
            curEnd = cur + 1;
            out.append(c);
        }
        return out.toString();
    }

    private Pattern firstMatch(List<Pattern> patterns, String text, int cur) {
        for (Pattern p : patterns) {
            if (cur + p.find.length() <= text.length()
                    && text.regionMatches(cur, p.find, 0, p.find.length())) {
                return p;
            }
        }
        return null;
    }

    private String processRules(List<Rule> rules, String text, int cur, int curEnd) {
        for (Rule rule : rules) {
            boolean matched = true;
            for (RuleMatch m : rule.matches) {
                if (!processMatch(m, text, cur, curEnd)) { matched = false; break; }
            }
            if (matched) return rule.replace;
        }
        return null;
    }

    private boolean processMatch(RuleMatch m, String text, int cur, int curEnd) {
        if (m.type == null || m.scope == null) return false;
        int chk = m.type.equals("prefix") ? cur - 1 : curEnd;
        boolean negative = m.scope.startsWith("!");
        String scope = negative ? m.scope.substring(1) : m.scope;
        boolean condition;
        switch (scope) {
            case "punctuation":
                condition = (chk < 0 && m.type.equals("prefix"))
                        || (chk >= text.length() && m.type.equals("suffix"))
                        || (chk >= 0 && chk < text.length() && isPunctuation(text.charAt(chk)));
                return condition != negative;
            case "vowel":
                condition = ((chk >= 0 && m.type.equals("prefix"))
                        || (chk < text.length() && m.type.equals("suffix")))
                        && chk >= 0 && chk < text.length() && isVowel(text.charAt(chk));
                return condition != negative;
            case "consonant":
                condition = ((chk >= 0 && m.type.equals("prefix"))
                        || (chk < text.length() && m.type.equals("suffix")))
                        && chk >= 0 && chk < text.length() && isConsonant(text.charAt(chk));
                return condition != negative;
            case "exact": {
                if (m.value == null) return false;
                int start, end;
                if (m.type.equals("prefix")) { start = cur - m.value.length(); end = cur; }
                else { start = curEnd; end = curEnd + m.value.length(); }
                boolean exact = start >= 0 && end < text.length()
                        && text.substring(start, end).equals(m.value);
                return exact != negative;
            }
            default:
                return true;
        }
    }
}
