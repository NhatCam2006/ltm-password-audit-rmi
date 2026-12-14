package worker;

import common.CoordinatorService;
import common.LoginResult;
import common.NetworkUtils;
import common.Protocol;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

public class WorkerGUI extends JFrame implements WorkerCallbackImpl.WorkerUiListener {
    private static final Color BG_CANVAS = new Color(244, 246, 249);
    private static final Color BORDER_GRAY = new Color(220, 225, 232);
    private static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 13);
    private static final Font FONT_BOLD = new Font("Segoe UI", Font.BOLD, 13);

    private final JTextField txtServerIp = new JTextField("127.0.0.1", 12);
    private final JComboBox<String> cmbSelfIp = new JComboBox<>();
    private final JTextField txtPort = new JTextField("1201", 6);
    private final JTextField txtUser = new JTextField("worker1", 8);
    private final JPasswordField txtPass = new JPasswordField("123", 6);
    private final JButton btnConnect = new JButton("Kết nối");
    private final JLabel lblStatus = new JLabel("● Chưa kết nối");
    private final JLabel lblActiveStrategy = new JLabel("Đang chờ việc...");
    private final JTextArea logArea = new JTextArea();

    private CoordinatorService coordinator;
    private WorkerCallbackImpl callback;
    private ScheduledExecutorService heartbeatExec;
    private String workerId;
    private String sessionToken;

    public WorkerGUI(String serverIp, String selfIp, int port, String user, String pass, boolean autoConnect) {
        setTitle("Máy phụ (Worker) — " + user + " :" + port);
        setSize(660, 440);
        setMinimumSize(new Dimension(620, 390));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationByPlatform(true);
        getContentPane().setBackground(BG_CANVAS);

        txtServerIp.setText(serverIp);
        txtPort.setText(String.valueOf(port));
        txtUser.setText(user);
        txtPass.setText(pass);

        txtServerIp.setFont(FONT_UI);
        txtPort.setFont(FONT_UI);
        txtUser.setFont(FONT_UI);
        txtPass.setFont(FONT_UI);

        cmbSelfIp.setFont(FONT_UI);
        cmbSelfIp.setPrototypeDisplayValue("192.168.100.100 (Wi-Fi Adapter)");
        cmbSelfIp.setPreferredSize(new Dimension(240, 28));
        for (String ip : NetworkUtils.getLocalIPv4WithLabels()) {
            cmbSelfIp.addItem(ip);
            if (selfIp != null && ip.startsWith(selfIp)) {
                cmbSelfIp.setSelectedItem(ip);
            }
        }

        btnConnect.setBackground(new Color(25, 135, 84));
        btnConnect.setForeground(Color.WHITE);
        btnConnect.setOpaque(true);
        btnConnect.setFont(FONT_BOLD);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // White config card
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_GRAY),
            BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 8);
        g.anchor = GridBagConstraints.WEST;

        g.gridx = 0; g.gridy = 0; card.add(boldLabel("IP Máy chính:"), g);
        g.gridx = 1; card.add(txtServerIp, g);
        g.gridx = 2; card.add(boldLabel("IP Máy này:"), g);
        g.gridx = 3; g.gridwidth = 3; card.add(cmbSelfIp, g);

        g.gridwidth = 1;
        g.gridx = 0; g.gridy = 1; card.add(boldLabel("Cổng Callback:"), g);
        g.gridx = 1; card.add(txtPort, g);
        g.gridx = 2; card.add(boldLabel("Tài khoản:"), g);
        g.gridx = 3; card.add(txtUser, g);
        g.gridx = 4; card.add(boldLabel("Mật khẩu:"), g);
        g.gridx = 5; card.add(txtPass, g);

        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actionBar.setOpaque(false);
        actionBar.add(btnConnect);
        lblStatus.setFont(FONT_BOLD);
        lblStatus.setForeground(new Color(180, 50, 50));
        actionBar.add(lblStatus);
        actionBar.add(new JLabel(" |  Chiến thuật:"));
        lblActiveStrategy.setFont(FONT_BOLD);
        actionBar.add(lblActiveStrategy);

        g.gridx = 0; g.gridy = 2; g.gridwidth = 6;
        g.insets = new Insets(8, 4, 2, 4);
        card.add(actionBar, g);

        root.add(card, BorderLayout.NORTH);

        // White log card
        JPanel logCard = new JPanel(new BorderLayout(0, 6));
        logCard.setBackground(Color.WHITE);
        logCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_GRAY),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        logCard.add(boldLabel("Nhật ký hoạt động"), BorderLayout.NORTH);
        logArea.setEditable(false);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        logCard.add(new JScrollPane(logArea), BorderLayout.CENTER);
        root.add(logCard, BorderLayout.CENTER);

        add(root);

        btnConnect.addActionListener(e -> {
            if (workerId == null) connect();
            else disconnect();
        });

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                disconnect();
            }
        });

        if (autoConnect) {
            SwingUtilities.invokeLater(this::connect);
        }
    }

    private JLabel boldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_BOLD);
        return l;
    }

    private void connect() {
        btnConnect.setEnabled(false);
        String serverIp = txtServerIp.getText().trim();
        String selfIp = NetworkUtils.extractIp((String) cmbSelfIp.getSelectedItem());
        int port = Integer.parseInt(txtPort.getText().trim());
        String user = txtUser.getText().trim();
        String pass = new String(txtPass.getPassword());

        new Thread(() -> {
            try {
                System.setProperty("java.rmi.server.hostname", selfIp);
                Registry reg = LocateRegistry.getRegistry(serverIp, Protocol.REGISTRY_PORT);
                coordinator = (CoordinatorService) reg.lookup(Protocol.SERVICE_NAME);

                callback = new WorkerCallbackImpl(port, user, null, null, coordinator, this);
                LoginResult res = coordinator.loginAndRegister(user, pass, user, selfIp + ":" + port, callback);
                if (!res.isSuccess()) {
                    callback.shutdown();
                    SwingUtilities.invokeLater(() -> {
                        btnConnect.setEnabled(true);
                        JOptionPane.showMessageDialog(this, res.getMessage(), "Từ chối đăng nhập", JOptionPane.WARNING_MESSAGE);
                    });
                    return;
                }

                this.workerId = res.getWorkerId();
                this.sessionToken = res.getSessionToken();
                callback.setCredentials(this.workerId, this.sessionToken);

                heartbeatExec = Executors.newSingleThreadScheduledExecutor();
                heartbeatExec.scheduleAtFixedRate(() -> {
                    try {
                        coordinator.heartbeat(workerId, sessionToken);
                    } catch (Exception ignored) {}
                }, Protocol.HEARTBEAT_INTERVAL_MS, Protocol.HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);

                SwingUtilities.invokeLater(() -> {
                    btnConnect.setEnabled(true);
                    btnConnect.setText("Ngắt kết nối");
                    btnConnect.setBackground(new Color(220, 53, 69));
                    lblStatus.setForeground(new Color(0, 135, 55));
                    lblStatus.setText("● ONLINE (" + workerId + ")");
                    onWorkerLog("Da ket noi thanh cong toi " + serverIp + " voi ID: " + workerId);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnConnect.setEnabled(true);
                    onWorkerLog("Loi ket noi: " + ex.getMessage());
                });
            }
        }).start();
    }

    private void disconnect() {
        if (heartbeatExec != null) heartbeatExec.shutdownNow();
        if (coordinator != null && workerId != null) {
            try {
                coordinator.unregister(workerId, sessionToken);
            } catch (Exception ignored) {}
        }
        if (callback != null) callback.shutdown();
        workerId = null;
        sessionToken = null;
        SwingUtilities.invokeLater(() -> {
            btnConnect.setText("Kết nối");
            btnConnect.setBackground(new Color(25, 135, 84));
            lblStatus.setForeground(new Color(180, 50, 50));
            lblStatus.setText("● Đã ngắt kết nối");
        });
    }

    @Override
    public void onWorkerLog(String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss").format(new Date());
        SwingUtilities.invokeLater(() -> {
            logArea.append("[" + ts + "] " + msg + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public void onActiveStrategyChanged(String strategyName) {
        SwingUtilities.invokeLater(() -> lblActiveStrategy.setText(strategyName));
    }
}
