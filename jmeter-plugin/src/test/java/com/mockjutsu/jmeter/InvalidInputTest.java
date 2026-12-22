package com.mockjutsu.jmeter;

import com.mockjutsu.jmeter.functions.MockJutsuCryptoFunction;
import com.mockjutsu.jmeter.functions.MockJutsuFinancialFunction;
import org.apache.jmeter.engine.util.CompoundVariable;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Invalid input in a JMeter function returns a marker: never an exception, never a default value. */
class InvalidInputTest {

    private JMeterVariables vars;

    @BeforeEach
    void setUp() {
        vars = new JMeterVariables();
        JMeterContextService.getContext().setVariables(vars);
    }

    @AfterEach
    void tearDown() {
        JMeterContextService.getContext().clear();
    }

    private static String run(MockJutsuBaseFunction fn, String... args) throws Exception {
        List<CompoundVariable> params = new ArrayList<>();
        for (String a : args) params.add(new CompoundVariable(a));
        fn.setParameters(params);
        return fn.execute(null, null);
    }

    private static String run(String... args) throws Exception {
        return run(new MockJutsuFinancialFunction(), args);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "cardnum:mastercrd", "no_such_type", "iban:visa", "balance:abc", "", "cardnum:mastercrd|mask"
    })
    void invalidInputReturnsMarker(String arg) throws Exception {
        String v = run(arg);
        assertTrue(v.startsWith("MOCKJUTSU_INVALID: "), v);
    }

    @Test
    void unsupportedLocaleReturnsMarker() throws Exception {
        assertTrue(run("iban", "XX").startsWith(InvalidInput.PREFIX));
    }

    @Test
    void messageNamesTheBadValue() throws Exception {
        assertTrue(run("cardnum:mastercrd").contains("mastercrd"));
    }

    @Test
    void validInputIsUntouched() throws Exception {
        assertTrue(run("cardnum:mastercard").matches("[25]\\d{15}"));
    }

    @Test
    void markerIsSafeInsideJsonXmlAndQuotes() throws Exception {
        for (String arg : List.of("cardnum:a\"b'c<d>&e\\f\ng", "a\"b<c>&d")) {
            String v = run(arg);
            assertTrue(v.startsWith(InvalidInput.PREFIX), v);
            assertTrue(v.matches("[^\\p{Cntrl}\"'`<>&\\\\]*"), v);
        }
    }

    @Test
    void variableDoesNotKeepPreviousValue() throws Exception {
        vars.put("card", "4532015112830366");
        String v = run("cardnum:mastercrd|TR|card");
        assertEquals(v, vars.get("card"));
        assertTrue(v.startsWith(InvalidInput.PREFIX), v);
    }

    @Test
    void multiTypeKeepsValidFieldsAndMarksTheBadOne() throws Exception {
        String v = run(new MockJutsuCryptoFunction(), "iban,no_such_type");
        assertTrue(v.matches("\\{\"iban\":\"TR\\d{24}\",\"no_such_type\":\"MOCKJUTSU_INVALID: [^\"]*\"}"), v);
    }

    @Test
    void sameProblemIsReportedOncePerTestRun() {
        assertTrue(InvalidInput.firstTime("p1", 1001));
        assertFalse(InvalidInput.firstTime("p1", 1001));
        assertTrue(InvalidInput.firstTime("p2", 1001));
        assertTrue(InvalidInput.firstTime("p1", 1002), "a new test run must report again");
    }

    @Test
    void loggedProblemsAreBounded() {
        int logged = 0;
        for (int i = 0; i < InvalidInput.MAX_LOGGED * 2; i++) if (InvalidInput.firstTime("v" + i, 2001)) logged++;
        assertEquals(InvalidInput.MAX_LOGGED, logged);
    }
}
