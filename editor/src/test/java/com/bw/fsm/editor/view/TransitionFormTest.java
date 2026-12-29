package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionData;
import org.testng.annotations.Test;

import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.List;
import java.util.stream.IntStream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class TransitionFormTest {

    @Test
    public void selectedTargetIsVisible() throws Exception {
        List<String> ids = IntStream.range(10, 50).mapToObj(i -> "s" + i).toList();
        TransitionForm[] form = new TransitionForm[1];
        SwingUtilities.invokeAndWait(() -> {
            form[0] = new TransitionForm(new TransitionData(false, List.of(), null, List.of("s40")), "", ids);
            form[0].setSize(form[0].getPreferredSize());
            layout(form[0]);
            form[0].addNotify();
        });
        // The list is scrolled afterwards.
        SwingUtilities.invokeAndWait(() -> {
            JList<?> list = find(form[0]);
            assertEquals(list.getSelectedValue(), "s40");
            JViewport viewport = (JViewport) list.getParent();
            assertTrue(viewport.getViewRect().contains(list.getCellBounds(30, 30)), viewport.getViewRect().toString());
        });
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container inner) {
                layout(inner);
            }
        }
    }

    private static JList<?> find(Container container) {
        for (Component child : container.getComponents()) {
            JList<?> list = child instanceof JList<?> found ? found
                    : child instanceof Container inner && !(child instanceof JComboBox) ? find(inner) : null;
            if (list != null) {
                return list;
            }
        }
        return null;
    }
}
