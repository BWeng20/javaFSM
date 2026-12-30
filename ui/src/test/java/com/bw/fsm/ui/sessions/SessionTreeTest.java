package com.bw.fsm.ui.sessions;

import static org.testng.Assert.assertNotNull;

import org.testng.annotations.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

public class SessionTreeTest {

    /**
     * Programs with plug-ins load the classes with a loader that is not the context class loader.
     */
    @Test
    public void iconsAreFoundInPlugIns() throws Exception {
        List<URL> classPath = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classPath.add(new File(entry).toURI().toURL());
        }
        ClassLoader platform = ClassLoader.getPlatformClassLoader();
        try (URLClassLoader loader = new URLClassLoader(classPath.toArray(URL[]::new), platform)) {
            SwingUtilities.invokeAndWait(() -> {
                Thread thread = Thread.currentThread();
                ClassLoader contextLoader = thread.getContextClassLoader();
                thread.setContextClassLoader(platform);
                try {
                    Consumer<Object> listener = session -> {
                    };
                    JTable tree = (JTable) loader.loadClass(SessionTree.class.getName()).getConstructor(Consumer.class)
                            .newInstance(listener);
                    JScrollPane scrollPane = new JScrollPane(tree);
                    tree.addNotify();
                    assertNotNull(scrollPane.getCorner(ScrollPaneConstants.UPPER_TRAILING_CORNER));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                } finally {
                    thread.setContextClassLoader(contextLoader);
                }
            });
        }
    }
}
