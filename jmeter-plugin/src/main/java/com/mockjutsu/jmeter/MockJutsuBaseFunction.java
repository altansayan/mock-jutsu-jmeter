package com.mockjutsu.jmeter;

import org.apache.jmeter.engine.util.CompoundVariable;
import org.apache.jmeter.functions.AbstractFunction;
import org.apache.jmeter.functions.InvalidVariableException;
import org.apache.jmeter.samplers.SampleResult;
import org.apache.jmeter.samplers.Sampler;
import org.apache.jmeter.threads.JMeterVariables;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

public abstract class MockJutsuBaseFunction extends AbstractFunction {

    private static final Set<String> LOCALES = Set.of("TR", "UK", "GB", "US", "DE", "FR", "RU");

    /** Types whose qualifier is a range, written {@code from..to}. */
    private static final Set<String> RANGE_TYPES = Set.of("balance", "date_between", "ai_sparse_vector");

    private CompoundVariable[] params = new CompoundVariable[0];

    protected abstract String typeDescription();

    @Override
    public String execute(SampleResult prev, Sampler current) throws InvalidVariableException {
        int n = params.length;
        String rawParam = n > 0 ? params[0].execute().trim() : "";

        // ─── Two usage modes (both produce clean output, no backslash escaping):
        //
        // A) Function Helper (1 JMeter param) → user types only the type:
        //      cardnum:visa   →  ${__mockjutsu_financial(cardnum:visa)}
        //
        // B) Manual / HOW-TO copy-paste (multiple JMeter params, comma = param separator):
        //      ${__mockjutsu_financial(cardnum:visa,mask)}       → param[0]=type, param[1]=mask
        //      ${__mockjutsu_financial(cardnum:visa,TR,mask)}    → param[0]=type, param[1]=TR, param[2]=mask
        //      ${__mockjutsu_financial(cardnum:visa,TR,myVar,mask)} → all four
        //
        // In mode B, JMeter treats each comma as a parameter separator (NOT escaped).
        // Mode A avoids trailing commas because getArgumentDesc() declares only 1 field.

        List<String>  typeList = new ArrayList<>();
        List<String>  qualList = new ArrayList<>();
        String        locale   = "";
        String        varName  = "";
        boolean       mask     = false;
        String        maybeLocale = "";   // two capitals, not a supported locale: typo or variable name
        String        strayRange  = "";   // e.g. the 5000 in balance:100|5000

        // ── Primary syntax: pipe-separated in single field (no JMeter escaping) ──
        // typeSpec[|locale][|varName][|mask]   e.g. cardnum:visa|TR|myVar|mask
        // JMeter does not escape | so Function Helper output stays clean.
        //
        // Backward compat: multi-param style (HOW-TO) still works:
        //   ${__mockjutsu_financial(cardnum:visa,TR,myVar,mask)} → params[0..3]

        if (rawParam.contains("|")) {
            // ── Pipe mode ───────────────────────────────────────────────────────
            // A regex keeps its own | and , inside brackets: reverse_regex:(cat|dog){1,2}|TR
            String[] segs = split(rawParam, '|', isRegex(rawParam));
            // first segment = typeSpec (may contain commas for multi-type)
            rawParam = segs[0].trim();
            for (int si = 1; si < segs.length; si++) {
                String s = segs[si].trim();
                if (s.isEmpty()) continue;
                if ("mask".equalsIgnoreCase(s))             mask   = true;
                else if (LOCALES.contains(s.toUpperCase(java.util.Locale.ROOT))) locale = s.toUpperCase(java.util.Locale.ROOT);
                else if (s.matches("[A-Z]{2}"))             maybeLocale = s;
                else if (Character.isDigit(s.charAt(0)))    strayRange = varName = s;
                else                                         varName = s;
            }
        } else {
            // ── Multi-param compat: ${__f(type,locale,varName,mask)} ────────────
            // "mask" keyword is recognized at any of the 3 optional positions.
            if (n > 1) {
                String p = params[1].execute().trim();
                if ("mask".equalsIgnoreCase(p)) mask = true;
                else if (!p.isEmpty()) locale = p.toUpperCase(java.util.Locale.ROOT);
            }
            if (n > 2) {
                String p = params[2].execute().trim();
                if ("mask".equalsIgnoreCase(p)) mask = true;
                else if (!p.isEmpty()) varName = p;
            }
            if (n > 3) {
                String p = params[3].execute().trim();
                if ("mask".equalsIgnoreCase(p) || "true".equalsIgnoreCase(p)) mask = true;
            }
        }

        // ── Parse typeSpec: comma-separated type[:qualifier] tokens ─────────────
        boolean seenSuffix = false;
        for (String tok : split(rawParam, ',', isRegex(rawParam))) {
            tok = tok.trim();
            if (tok.isEmpty()) continue;
            String tokLower = tok.toLowerCase(java.util.Locale.ROOT);
            String tokUpper = tok.toUpperCase(java.util.Locale.ROOT);
            if ("mask".equals(tokLower)) {
                mask = true; seenSuffix = true;
            } else if (LOCALES.contains(tokUpper)) {
                if (locale.isEmpty()) locale = tokUpper;
                seenSuffix = true;
            } else if (!seenSuffix) {
                int colon = tokLower.indexOf(':');
                if (colon >= 0) {
                    typeList.add(tokLower.substring(0, colon).trim());
                    qualList.add(tok.substring(colon + 1).trim());
                } else {
                    typeList.add(tokLower);
                    qualList.add("");
                }
            } else {
                if (varName.isEmpty()) varName = tok;
            }
        }

        // iban|ES must not silently produce a TR value. With a locale present (iban|TR|ES)
        // the word can only be a variable name.
        if (!maybeLocale.isEmpty()) {
            if (locale.isEmpty())       locale  = maybeLocale;   // rejected by the registry
            else if (varName.isEmpty()) varName = maybeLocale;
        }
        if (locale.isEmpty()) locale = "TR";

        // balance:100|5000 — the pipe already separates options, so the range end never arrives.
        if (!strayRange.isEmpty()) {
            for (int i = 0; i < typeList.size(); i++) {
                String q = qualList.get(i);
                if (RANGE_TYPES.contains(typeList.get(i)) && !q.isEmpty() && !q.contains("..")) {
                    return store(varName, InvalidInput.report(getReferenceKey() + "(" + rawParam + "|" + strayRange + ")",
                        new InvalidParameterException("Write the range with two dots: "
                            + typeList.get(i) + ":" + q + ".." + strayRange)));
                }
            }
        }

        String[] types      = typeList.toArray(new String[0]);
        String[] qualifiers = qualList.toArray(new String[0]);

        // ─── Generate ────────────────────────────────────────────────────────
        String source = getReferenceKey() + "(" + rawParam + ")";
        String result;
        if (types.length == 0) {
            result = InvalidInput.report(source, new InvalidParameterException("No data type specified"));
        } else if (types.length == 1) {
            result = generateOne(types[0], locale, qualifiers[0], mask, source);
        } else {
            StringBuilder sb = new StringBuilder("{");
            for (int i = 0; i < types.length; i++) {
                String val = generateOne(types[i], locale, qualifiers[i], mask, source);
                sb.append('"').append(InvalidInput.sanitise(types[i])).append("\":").append(toJsonValue(val));
                if (i < types.length - 1) sb.append(',');
            }
            sb.append('}');
            result = sb.toString();
        }

        return store(varName, result);
    }

    /** Also stored for invalid input: otherwise the variable keeps the previous value. */
    private String store(String varName, String result) {
        if (!varName.isEmpty()) {
            JMeterVariables vars = getVariables();
            if (vars != null) vars.put(varName, result);
        }
        return result;
    }

    /** One value, or the {@link InvalidInput#PREFIX} marker: a typo must not stop the thread. */
    private static String generateOne(String type, String locale, String qualifier, boolean mask, String source) {
        try {
            String raw = MockJutsuRegistry.generate(type, locale, qualifier);
            return mask ? MaskerUtil.mask(type, raw) : raw;
        } catch (MockJutsuException e) {
            return InvalidInput.report(source, e);
        }
    }

    private static String toJsonValue(String val) {
        if (val.startsWith("{") || val.startsWith("[")) return val;
        StringBuilder sb = new StringBuilder(val.length() + 16);
        sb.append('"');
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default   -> { if (c < 0x20) sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c)); else sb.append(c); }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    @Override
    public List<String> getArgumentDesc() {
        return List.of(
            "type[:qualifier][|locale][|varName][|mask]  —  " + typeDescription()
                + "  ·  pipe separates options, e.g. cardnum:visa|TR|myVar|mask"
        );
    }

    @Override
    public void setParameters(Collection<CompoundVariable> parameters) throws InvalidVariableException {
        checkParameterCount(parameters, 1, 4);
        params = parameters.toArray(new CompoundVariable[0]);
    }

    private static boolean isRegex(String param) {
        return param.regionMatches(true, 0, "reverse_regex:", 0, 14);
    }

    /** Splits at every separator, or only outside ( ), [ ], { } and not after a backslash. */
    private static String[] split(String s, char separator, boolean outsideBrackets) {
        List<String> parts = new ArrayList<>();
        int depth = 0, start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (outsideBrackets && c == '\\') { i++; continue; }
            if (outsideBrackets && "([{".indexOf(c) >= 0) depth++;
            else if (outsideBrackets && ")]}".indexOf(c) >= 0) depth--;
            else if (c == separator && depth <= 0) { parts.add(s.substring(start, i)); start = i + 1; }
        }
        parts.add(s.substring(start));
        return parts.toArray(new String[0]);
    }
}
