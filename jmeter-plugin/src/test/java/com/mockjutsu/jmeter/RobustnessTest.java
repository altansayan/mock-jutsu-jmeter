package com.mockjutsu.jmeter;

import com.mockjutsu.jmeter.functions.MockJutsuMaskerFunction;
import org.apache.jmeter.engine.util.CompoundVariable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** JVM locale and fail-closed masking. */
class RobustnessTest {

    /** Every type, generated and masked while the JVM runs in Arabic, Persian or Turkish. */
    @ParameterizedTest
    @ValueSource(strings = {"ar-EG", "fa-IR", "tr-TR", "th-TH-u-nu-thai"})
    void outputDoesNotDependOnTheJvmLocale(String tag) {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag(tag));
        try {
            for (String type : MockJutsuRegistry.allTypes()) {
                for (int i = 0; i < 5; i++) {
                    String v = MockJutsuRegistry.generate(type.toUpperCase(Locale.ROOT), "DE");
                    assertTrue(v.chars().noneMatch(c -> Character.isDigit(c) && c > '9'), type + ": " + v);
                    MaskerUtil.mask(type.toUpperCase(Locale.ROOT), v);
                }
            }
            assertEquals("****", MaskerUtil.mask("PIN", "4321"));
            assertEquals("DE89 **** **** **** **30 00", MaskerUtil.mask("IBAN", "DE89370400440532013000"));
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void maskingFailsClosed() {
        for (String[] c : new String[][]{{"nin", "QQ123456"}, {"sgk", "12345678901234567890123456"}, {"mac_address", "a4c3.f03d.8e21"},
                {"plate", "34ABC123"}, {"ipv4", "not-an-ip"}, {"birthdate", "14.05.1990"}, {"order_id", "ORD-12"}, {"utr", "12345"},
                {"in_pan", "ABCDE"}, {"username", ""}, {"in_gstin", "29ABC"}}) {
            String masked = MaskerUtil.mask(c[0], c[1]);
            assertTrue(c[1].isEmpty() || masked.contains("*") && !masked.contains(c[1]), c[0] + " -> " + masked);
        }
        assertNull(MaskerUtil.mask("iban", null));
        assertThrows(UnknownDataTypeException.class, () -> MaskerUtil.mask("foo", "123"));
    }

    @Test
    void noIbanSurvivesInBankDocuments() {
        Pattern iban = Pattern.compile("(?<![A-Z0-9])[A-Z]{2}\\d{2}[A-Z0-9]{11,30}(?![A-Z0-9])");
        for (String type : new String[]{"camt053", "mt940", "pain001", "sepa_mandate", "sepa_qr", "transaction"}) {
            for (int i = 0; i < 50; i++) {
                String raw = MockJutsuRegistry.generate(type, "DE");
                String masked = MaskerUtil.mask(type, raw);
                Matcher m = iban.matcher(raw);
                assertTrue(m.find(), type);
                do assertFalse(masked.contains(m.group()), type); while (m.find());
            }
        }
    }

    @Test
    void maskerFunctionMarksAnUnknownType() throws Exception {
        MockJutsuMaskerFunction f = new MockJutsuMaskerFunction();
        f.setParameters(List.of(new CompoundVariable("foo"), new CompoundVariable("123")));
        String out = f.execute(null, null);
        assertTrue(out.startsWith(InvalidInput.PREFIX) && !out.contains("123"), out);
        f.setParameters(List.of(new CompoundVariable("tckn"), new CompoundVariable("25123456794")));
        assertEquals("25*******94", f.execute(null, null));
    }

    @Test
    void everyFunctionNameInTheReadmeExists() throws Exception {
        java.util.Set<String> keys = new java.util.HashSet<>(List.of(new MockJutsuFunction().getReferenceKey()));
        java.io.File[] classes = new java.io.File(MockJutsuMaskerFunction.class.getResource("MockJutsuMaskerFunction.class").toURI())
            .getParentFile().listFiles();
        for (java.io.File f : classes) {
            if (!f.getName().matches("MockJutsu\\w*Function\\.class")) continue;
            Class<?> c = Class.forName("com.mockjutsu.jmeter.functions." + f.getName().replace(".class", ""));
            if (!java.lang.reflect.Modifier.isAbstract(c.getModifiers()))
                keys.add(((org.apache.jmeter.functions.AbstractFunction) c.getDeclaredConstructor().newInstance()).getReferenceKey());
        }
        assertTrue(keys.size() > 40, keys.toString());
        Matcher m = Pattern.compile("__mockjutsu(?!_(?:xxx|<))\\w*").matcher(java.nio.file.Files.readString(java.nio.file.Path.of("../README.md")));
        while (m.find()) assertTrue(keys.contains(m.group()), "README names a function that does not exist: " + m.group());
    }
}
