package com.bw.fsm.editor.document;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

public class ScxmlCheckerTest {

    private static List<String> check(String content) throws DocumentException {
        return ScxmlChecker.check(new ScxmlDocument("<scxml" + content + "</scxml>")).stream()
                .map(Problem::toString).toList();
    }

    @Test
    public void correctDocumentsHaveNoProblems() throws DocumentException {
        assertEquals(check(">"), List.of());
        assertEquals(check("""
                 initial="p1b">
                <parallel id="p">
                    <state id="p1"><state id="p1a"/><state id="p1b"><transition event="e" target="p1a"/></state></state>
                    <state id="p2"><state id="p2a"/></state>
                    <transition event="h" target="h"/>
                    <transition event="stay"/>
                </parallel>
                <state id="s">
                    <history id="h"><transition target="s2"/></history>
                    <initial><transition target="s1"/></initial>
                    <state id="s1"/>
                    <state id="s2"/>
                    <transition event="s" target="s f"/>
                </state>
                <final id="f"/>"""), List.of());
    }

    @Test
    public void wrongReferencesAreFound() throws DocumentException {
        assertEquals(check("""
                 initial="x">
                <state id="a" initial="b"><transition event="e" target="a y"/><state id="c"/></state>
                <state id="b"><initial><transition target="z"/></initial><state id="a"/></state>"""),
                List.of("Unknown target \"x\"",
                        "a: The initial state \"b\" is not inside of this state",
                        "a: Unknown target \"y\"",
                        "a: The state can't be reached",
                        "b: Unknown target \"z\"",
                        "b: The state can't be reached",
                        "a: The name is used more than once"));
    }

    /**
     * These are the problems that both runtimes don't accept.
     */
    @Test
    public void onlyProblemsThatPreventTheStartAreErrors() throws DocumentException {
        List<Problem> problems = new ArrayList<>(ScxmlChecker.check(new ScxmlDocument("""
                <scxml initial="x">
                <state id="a" initial="b"><transition event="e" target="y"/><history id="h"/><state id="c"/></state>
                <state id="b"><initial><transition target="z"/></initial><state id="b"/></state></scxml>""")));
        problems.addAll(ScxmlChecker.check(new ScxmlDocument("""
                <scxml xmlns:xi="http://www.w3.org/2001/XInclude"><xi:include href="i.xml" parse="text"/></scxml>""")));
        assertEquals(problems.stream().filter(Problem::isError).map(Problem::message).toList(),
                List.of("Unknown target \"x\"", "Unknown target \"y\"", "Unknown target \"z\"",
                        "\"i.xml\" can't be found before the document is stored"));
        assertTrue(problems.stream().filter(problem -> !problem.isError()).count() >= 4, problems.toString());
    }

    @Test
    public void unreachableStatesAreFound() throws DocumentException {
        assertEquals(check("""
                >
                <state id="a"><history id="h"/><state id="a1"/><state id="a2"/></state>
                <state id="b"><transition target="b1"/><state id="b1"/></state>"""),
                List.of("h: The history has no transition to a default state", "h: The state can't be reached",
                        "a2: The state can't be reached", "b: The state can't be reached"));
        // Only a state of the first region is entered directly, but the other one is entered too.
        assertEquals(check("""
                >
                <state id="a"><transition target="r1b"/></state>
                <parallel id="p">
                    <state id="r1"><state id="r1a"/><state id="r1b"/></state>
                    <state id="r2"><state id="r2a"/><state id="r2b"/></state>
                </parallel>"""),
                List.of("r1a: The state can't be reached", "r2b: The state can't be reached"));
    }

    @Test
    public void includedStatesAreNotReported() throws DocumentException {
        assertEquals(check("""
                 xmlns:xi="http://www.w3.org/2001/XInclude"><state id="a"><transition target="x"/></state>
                <state id="b"/><xi:include href="x.xml" parse="text"/>"""),
                List.of("\"x.xml\" can't be found before the document is stored"));
    }
}
