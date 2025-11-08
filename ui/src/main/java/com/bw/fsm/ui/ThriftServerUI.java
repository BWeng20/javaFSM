package com.bw.fsm.ui;

import com.bw.fsm.ui.sessions.SessionRowModel;
import com.formdev.flatlaf.fonts.roboto.FlatRobotoFont;
import com.formdev.flatlaf.util.SystemInfo;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.*;
import org.netbeans.swing.outline.*;

/**
 * A basic UI to run a Remote Trace Server to monitor and control the FSM runtime.
 */
public class ThriftServerUI extends JPanel {

    private final JLabel connectionStatusLabel;
    private final JTextField address;
    private final JButton startStop;
    private final Outline events;

    private RowModel rowModel;


    private boolean running = false;

    public ThriftServerUI() {
        super(new BorderLayout(5,5));

        connectionStatusLabel = new JLabel(IconTool.getIcon("connection"));
        startStop = new JButton("Start");

        JPanel controls = new JPanel(new GridBagLayout());

        GridBagConstraints gc = new GridBagConstraints();
        gc.weighty = 0;
        gc.weightx = 0;
        gc.gridx = 0;
        gc.gridy = 0;
        gc.fill = GridBagConstraints.NONE;
        gc.insets = new Insets( 0, 5, 5, 5 );

        address = new JTextField(30);
        JLabel addressLabel =  new JLabel("Address" );
        addressLabel.setLabelFor(address);
        controls.add(addressLabel, gc);
        gc.gridx ++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        controls.add(address, gc);

        startStop.addActionListener(e -> {
            if ( running )
                stop();
            else
                start();
        });

        gc.gridx = 0;
        gc.gridy ++;
        gc.weightx = 0;
        gc.gridwidth = 2;
        gc.fill = GridBagConstraints.NONE;
        controls.add( startStop, gc );

        gc.weightx = 1;
        gc.weighty = 1;
        gc.gridy ++;
        gc.fill = GridBagConstraints.BOTH;

        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode());
        rowModel = new SessionRowModel();

        OutlineModel outlineModel = DefaultOutlineModel.createOutlineModel(model, rowModel);
        events = new Outline(outlineModel);
        controls.add( new JScrollPane(events), gc );

        JPanel status = new JPanel(new BorderLayout());
        status.setBorder( BorderFactory.createEmptyBorder(3,5,3, 5));

        connectionStatusLabel.setForeground(Color.RED);

        status.add( BorderLayout.LINE_START, connectionStatusLabel);


        add( BorderLayout.CENTER, controls);
        add( BorderLayout.SOUTH, status);
    }

    protected void stop() {
        running = false;
        connectionStatusLabel.setForeground(Color.RED);
        address.setEditable(true);
    }

    protected void start() {
        running = true;
        connectionStatusLabel.setForeground(Color.GREEN);
        address.setEditable(false);
    }



    public static void main(String[] args) {

        FlatRobotoFont.installLazy();
        if (SystemInfo.isLinux) {
            JFrame.setDefaultLookAndFeelDecorated(true);
            JDialog.setDefaultLookAndFeelDecorated(true);
        }

        com.formdev.flatlaf.FlatDarkLaf.setup();

        JFrame frame = new JFrame("FSM ThriftServer");

        ThriftServerUI panel = new ThriftServerUI();
        frame.setContentPane( panel );

        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
    }

}
