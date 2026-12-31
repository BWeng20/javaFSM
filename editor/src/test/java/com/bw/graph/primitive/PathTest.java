package com.bw.graph.primitive;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.view.SvgExport;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the form of the curves in the exported images.
 */
public class PathTest {

    private static final Pattern CURVE = Pattern.compile(" d='(M[^'Z]*[QC][^'Z]*)'");

    /**
     * Gets the curves of all paths, each one with the coordinates of start, control points and end.
     */
    private static List<List<double[]>> getPaths(String content) throws Exception {
        ScxmlDocument document = new ScxmlDocument("<scxml xmlns:md='http://berndwengenroth.de/GraphExtension/1.0'>"
                + content + "</scxml>");
        List<List<double[]>> paths = new ArrayList<>();
        Matcher matcher = CURVE.matcher(SvgExport.toSvg(document, document.getRoot()));
        while (matcher.find()) {
            List<double[]> curves = new ArrayList<>();
            double[] last = null;
            for (String part : matcher.group(1).split("(?=[MQC])")) {
                double[] points = Arrays.stream(part.substring(1).trim().split(" ")).mapToDouble(Double::parseDouble).toArray();
                if (last != null) {
                    double[] curve = new double[points.length + 2];
                    System.arraycopy(last, last.length - 2, curve, 0, 2);
                    System.arraycopy(points, 0, curve, 2, points.length);
                    curves.add(curve);
                }
                last = points;
            }
            paths.add(curves);
        }
        return paths;
    }

    private static double getStartAngle(double[] curve) {
        return Math.atan2(curve[3] - curve[1], curve[2] - curve[0]);
    }

    private static double getEndAngle(double[] curve) {
        int end = curve.length - 2;
        return Math.atan2(curve[end + 1] - curve[end - 1], curve[end] - curve[end - 2]);
    }

    private static void assertSmooth(List<double[]> path) {
        for (int i = 1; i < path.size(); ++i) {
            double difference = getStartAngle(path.get(i)) - getEndAngle(path.get(i - 1));
            assertEquals(Math.cos(difference), 1, 0.001, "Bend at point " + i);
        }
    }

    @Test
    public void calculatedPathsHaveNoBends() throws Exception {
        // The states of the traffic light, the last transition leads around "green".
        List<List<double[]>> paths = getPaths("""
                <state id="red"><transition event="time.red" target="green"/></state>
                <state id="green"><transition event="time.green" target="yellow"/></state>
                <state id="yellow"><transition event="time.yellow" target="red"/></state>""");
        assertTrue(paths.stream().anyMatch(path -> path.size() > 2));
        paths.forEach(PathTest::assertSmooth);
    }

    @Test
    public void pathsWithControlPointsHaveNoBends() throws Exception {
        List<List<double[]>> paths = getPaths("""
                <state id="a" md:pos="50 20 50 20 60 80">
                    <transition event="loop" target="a"/>
                    <transition event="e" target="b" md:source-pos="30 80" md:target-pos="30 80"
                        md:path-control-pos="100 180 160 150 220 190"/>
                </state>
                <state id="b" md:pos="330 20 330 20 60 80"/>""");
        assertTrue(paths.stream().anyMatch(path -> path.size() == 4), "" + paths.size());
        paths.forEach(PathTest::assertSmooth);
    }

    /**
     * Positions at the target and the expected direction of the path.
     */
    @DataProvider
    public Object[][] sides() {
        return new Object[][]{{"0 40", 0}, {"60 40", 180}, {"30 0", 90}, {"30 80", -90}};
    }

    @Test(dataProvider = "sides")
    public void pathsEndPerpendicularToTheBorder(String position, int angle) throws Exception {
        for (String control : List.of("", "md:path-control-pos='200 150'")) {
            List<List<double[]>> paths = getPaths("""
                    <state id="a" md:pos="50 20 50 20 60 80">
                        <transition event="e" target="b" md:source-pos="60 40" md:target-pos="%s" %s/>
                    </state>
                    <state id="b" md:pos="330 220 330 220 60 80"/>""".formatted(position, control));
            // Ignore the start arrow.
            List<double[]> path = paths.stream().filter(curves -> curves.getFirst()[0] == 110).findFirst().orElseThrow();
            assertEquals(path.size(), control.isEmpty() ? 1 : 2);
            double difference = getEndAngle(path.getLast()) - Math.toRadians(angle);
            assertEquals(Math.cos(difference), 1, 0.001, position + " " + control);
        }
    }
}
