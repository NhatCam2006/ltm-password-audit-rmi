package coordinator;

import common.NetworkUtils;
import common.Protocol;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import strategy.MarkovTrainer;

public class CoordinatorGUI extends JFrame implements CoordinatorListener {
    private static final Color BG_CANVAS = new Color(244, 246, 249);
    private static final Color BORDER_GRAY = new Color(220, 225, 232);
    private static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 13);
    private static final Font FONT_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    private static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 16);

    private static final String[][] PRESETS = {
        {"1qaz@WSX  (Lướt bàn phím)", "1qaz@WSX", ""},
        {"Cam@2006  (Gợi ý cá nhân)", "Cam@2006", "Cam, 2006"},
        {"VietNam@2026!  (Khuôn cấu trúc)", "VietNam@2026!", ""},
        {"P@ssw0rd  (Biến đổi quy tắc)", "P@ssw0rd", ""},
        {"nguyen  (Mô hình tự học Markov)", "nguyen", ""}
    };

    private final JComboBox<String> ipCombo = new JComboBox<>();
    private final JButton btnStartServer = new JButton("Bật Server");
    private final JButton btnOpenLocalWorker = new JButton("+ Mở 1 Worker tại đây");
    private final JLabel lblServerStatus = new JLabel("● Chưa bật");

    private final JComboBox<String> cmbPreset = new JComboBox<>();
    private final JTextField txtPassword = new JTextField("1qaz@WSX", 12);
    private final JTextField txtHints = new JTextField("Cam, 2006", 12);
    private final JLabel lblHashPreview = new JLabel();

    private final JButton btnRunFast = new JButton("1. Chạy đua 5 cách");
    private final JButton btnRunFailover = new JButton("2. Demo tắt máy (Chịu lỗi)");
    private final JButton btnRunDemo10 = new JButton("3. Chạy 10 mẫu & Xếp hạng");
    private final JButton btnAbort = new JButton("Dừng");
    private final JCheckBox chkRunAll = new JCheckBox("Chạy hết cả 5 cách");

    private final JLabel lblBanner = new JLabel("  Sẵn sàng — Bấm 'Bật Server', kết nối Máy phụ rồi chọn 1 nút Demo.");
    private final JLabel lblFooterLog = new JLabel("  Chờ sự kiện...");

    private final DefaultTableModel workerModel = new DefaultTableModel(
        new String[]{"Worker", "IP:Port", "Trạng thái", "Đang chạy"}, 0);
    private final DefaultTableModel strategyModel = new DefaultTableModel(
        new String[]{"Chiến thuật", "Máy phụ", "Lần", "Trạng thái", "Đã thử", "Thời gian (ms)", "Tốc độ (thử/s)"}, 0);
    private final JTextArea logArea = new JTextArea();

    private final DefaultTableModel rankingModel = new DefaultTableModel(
        new String[]{"Hạng", "Chiến thuật", "Số lần thắng", "Tổng lượt chạy", "Tỉ lệ thắng", "TG thắng TB (ms)", "Tốc độ TB (thử/s)"}, 0);
    private final DefaultTableModel historyModel = new DefaultTableModel(
        new String[]{"Mã phiên", "Trạng thái", "Mật khẩu tìm được", "Chiến thuật thắng", "Máy thắng", "Vòng băm", "Tổng TG (ms)", "Thời điểm"}, 0);

    private final JTabbedPane tabs = new JTabbedPane();
    private CoordinatorImpl coordinator;
    private final AuditDAO dao = new AuditDAO();
    private volatile boolean stopDemoSuite = false;

    public CoordinatorGUI() {
        setTitle("Máy chính — Kiểm thử Độ mạnh Mật khẩu Phân tán (Java RMI)");
        setSize(1160, 740);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_CANVAS);
        setLayout(new BorderLayout(0, 0));

        ipCombo.setPrototypeDisplayValue("192.168.100.100 (Wi-Fi Adapter)");
        ipCombo.setPreferredSize(new Dimension(230, 30));
        ipCombo.setFont(FONT_UI);
        for (String ip : NetworkUtils.getLocalIPv4WithLabels()) {
            ipCombo.addItem(ip);
        }
        cmbPreset.setFont(FONT_UI);
        for (String[] p : PRESETS) {
            cmbPreset.addItem(p[0]);
        }

        txtPassword.setFont(FONT_UI);
        txtHints.setFont(FONT_UI);
        lblHashPreview.setFont(new Font("Consolas", Font.PLAIN, 12));
        lblHashPreview.setForeground(new Color(100, 110, 125));
        logArea.setEditable(false);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 12));

        styleButton(btnStartServer, new Color(33, 115, 70), Color.WHITE);
        styleButton(btnOpenLocalWorker, new Color(75, 85, 99), Color.WHITE);
        btnOpenLocalWorker.setEnabled(false);
        styleButton(btnRunFast, new Color(25, 135, 84), Color.WHITE);
        styleButton(btnRunFailover, new Color(217, 119, 6), Color.WHITE);
        styleButton(btnRunDemo10, new Color(13, 110, 253), Color.WHITE);
        styleButton(btnAbort, new Color(220, 53, 69), Color.WHITE);

        add(buildHeaderBar(), BorderLayout.NORTH);

        tabs.setFont(FONT_BOLD);
        tabs.addTab("1. Demo trực tiếp", buildDemoTab());
        tabs.addTab("2. Xếp hạng & Lịch sử", buildRankingTab());
        tabs.addTab("3. Nhật ký hệ thống", buildLogTab());
        add(tabs, BorderLayout.CENTER);

        wireEvents();
        updateHashPreview();
    }

    private JPanel buildHeaderBar() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(Color.WHITE);
        header.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_GRAY),
            BorderFactory.createEmptyBorder(10, 16, 10, 16)
        ));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("Kiểm thử Mật khẩu Phân tán (Java RMI)");
        title.setFont(FONT_TITLE);
        lblServerStatus.setFont(FONT_BOLD);
        lblServerStatus.setForeground(new Color(180, 50, 50));
        left.add(title);
        left.add(lblServerStatus);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JLabel lblIp = new JLabel("IP:");
        lblIp.setFont(FONT_BOLD);
        right.add(lblIp);
        right.add(ipCombo);
        right.add(btnStartServer);
        right.add(btnOpenLocalWorker);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildDemoTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 10, 14));

        // Control Card
        JPanel ctrlBody = new JPanel();
        ctrlBody.setLayout(new BoxLayout(ctrlBody, BoxLayout.Y_AXIS));
        ctrlBody.setOpaque(false);

        JPanel rowA = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        rowA.setOpaque(false);
        rowA.add(labelBold("Mẫu nhanh:"));
        rowA.add(cmbPreset);
        rowA.add(labelBold("Mật khẩu:"));
        rowA.add(txtPassword);
        rowA.add(labelBold("Gợi ý:"));
        rowA.add(txtHints);
        rowA.add(lblHashPreview);

        JPanel rowB = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        rowB.setOpaque(false);
        btnRunFast.setEnabled(false);
        btnRunFailover.setEnabled(false);
        btnRunDemo10.setEnabled(false);
        btnAbort.setEnabled(false);
        chkRunAll.setFont(FONT_UI);
        chkRunAll.setOpaque(false);
        rowB.add(btnRunFast);
        rowB.add(btnRunFailover);
        rowB.add(btnRunDemo10);
        rowB.add(btnAbort);
        rowB.add(chkRunAll);

        ctrlBody.add(rowA);
        ctrlBody.add(rowB);

        JPanel topStack = new JPanel(new BorderLayout(0, 10));
        topStack.setOpaque(false);
        topStack.add(createCard("Điều khiển Demo", ctrlBody), BorderLayout.NORTH);

        lblBanner.setOpaque(true);
        lblBanner.setBackground(new Color(233, 237, 242));
        lblBanner.setForeground(new Color(45, 55, 72));
        lblBanner.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblBanner.setPreferredSize(new Dimension(1000, 42));
        lblBanner.setBorder(BorderFactory.createLineBorder(BORDER_GRAY));
        topStack.add(lblBanner, BorderLayout.SOUTH);

        root.add(topStack, BorderLayout.NORTH);

        // Side-by-side Tables
        JTable tblWorkers = createStyledTable(workerModel);
        JPanel leftCard = createCard("Máy phụ đang kết nối", new JScrollPane(tblWorkers));

        JTable tblStrategies = createStyledTable(strategyModel);
        JPanel rightCard = createCard("Tiến độ 5 Chiến thuật dò", new JScrollPane(tblStrategies));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCard, rightCard);
        split.setResizeWeight(0.38);
        split.setDividerSize(8);
        split.setBorder(null);
        split.setOpaque(false);
        root.add(split, BorderLayout.CENTER);

        // Footer single-line status
        lblFooterLog.setFont(new Font("Consolas", Font.PLAIN, 12));
        lblFooterLog.setForeground(new Color(90, 100, 115));
        lblFooterLog.setPreferredSize(new Dimension(1000, 24));
        root.add(lblFooterLog, BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildRankingTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.setOpaque(false);
        JButton btnRefresh = new JButton("Làm mới từ PostgreSQL");
        styleButton(btnRefresh, new Color(55, 65, 81), Color.WHITE);
        btnRefresh.addActionListener(e -> refreshRankingsAndHistory());
        bar.add(btnRefresh);
        root.add(bar, BorderLayout.NORTH);

        JPanel tables = new JPanel(new GridLayout(2, 1, 10, 10));
        tables.setOpaque(false);
        tables.add(createCard("Bảng Xếp hạng 5 Chiến thuật tốt nhất", new JScrollPane(createStyledTable(rankingModel))));
        tables.add(createCard("Lịch sử 20 phiên kiểm thử gần nhất", new JScrollPane(createStyledTable(historyModel))));
        root.add(tables, BorderLayout.CENTER);
        return root;
    }

    private JPanel buildLogTab() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        root.add(createCard("Nhật ký sự kiện chi tiết", new JScrollPane(logArea)), BorderLayout.CENTER);
        return root;
    }

    private JPanel createCard(String title, JComponent content) {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_GRAY),
            BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));
        JLabel lbl = new JLabel(title);
        lbl.setFont(FONT_BOLD);
        lbl.setForeground(new Color(30, 41, 59));
        card.add(lbl, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private JLabel labelBold(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_BOLD);
        return l;
    }

    private void styleButton(JButton btn, Color bg, Color fg) {
        btn.setBackground(bg);
        btn.setForeground(fg);
        btn.setOpaque(true);
        btn.setFont(FONT_BOLD);
    }

    private JTable createStyledTable(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setFont(FONT_UI);
        table.setGridColor(new Color(234, 236, 239));
        table.getTableHeader().setFont(FONT_BOLD);
        table.setDefaultRenderer(Object.class, new StatusCellRenderer());
        return table;
    }

    private static class StatusCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            String raw = value == null ? "" : value.toString();
            String display = raw;
            if ("ONLINE".equals(raw)) display = "Sẵn sàng";
            else if ("BUSY".equals(raw) || "RUNNING".equals(raw)) display = "Đang chạy";
            else if ("FOUND".equals(raw)) display = "TÌM THẤY";
            else if ("REASSIGNED".equals(raw)) display = "Chuyển giao";
            else if ("ABORTED".equals(raw)) display = "Đã dừng";
            else if ("EXHAUSTED".equals(raw)) display = "Không thấy";

            Component c = super.getTableCellRendererComponent(table, display, isSelected, hasFocus, row, column);
            if (!isSelected) {
                if ("FOUND".equals(raw) || "ONLINE".equals(raw)) {
                    c.setBackground(new Color(220, 245, 228));
                    c.setForeground(new Color(15, 100, 40));
                } else if ("BUSY".equals(raw) || "RUNNING".equals(raw)) {
                    c.setBackground(new Color(223, 238, 255));
                    c.setForeground(new Color(15, 70, 150));
                } else if ("REASSIGNED".equals(raw)) {
                    c.setBackground(new Color(255, 236, 204));
                    c.setForeground(new Color(165, 75, 0));
                } else if ("ABORTED".equals(raw) || "EXHAUSTED".equals(raw)) {
                    c.setBackground(new Color(245, 246, 248));
                    c.setForeground(new Color(110, 115, 125));
                } else {
                    c.setBackground(Color.WHITE);
                    c.setForeground(Color.BLACK);
                }
            }
            return c;
        }
    }

    private void wireEvents() {
        DocumentListener dl = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateHashPreview(); }
            public void removeUpdate(DocumentEvent e) { updateHashPreview(); }
            public void changedUpdate(DocumentEvent e) { updateHashPreview(); }
        };
        txtPassword.getDocument().addDocumentListener(dl);

        cmbPreset.addActionListener(e -> {
            int idx = cmbPreset.getSelectedIndex();
            if (idx >= 0 && idx < PRESETS.length) {
                txtPassword.setText(PRESETS[idx][1]);
                txtHints.setText(PRESETS[idx][2]);
            }
        });

        btnStartServer.addActionListener(e -> startServerAndTrain());
        btnOpenLocalWorker.addActionListener(e -> {
            String bindIp = NetworkUtils.extractIp((String) ipCombo.getSelectedItem());
            new worker.WorkerGUI(bindIp, bindIp, 1205, "worker1", "123", true).setVisible(true);
        });
        btnRunFast.addActionListener(e -> runSingleAudit(200));
        btnRunFailover.addActionListener(e -> runSingleAudit(1500));
        btnRunDemo10.addActionListener(e -> runDemo10Suite());
        btnAbort.addActionListener(e -> {
            stopDemoSuite = true;
            if (coordinator != null) coordinator.abortCurrentJob();
        });
    }

    private void updateHashPreview() {
        String h = Protocol.hashPassword(txtPassword.getText(), 1);
        lblHashPreview.setText("SHA-256: " + (h.length() > 12 ? h.substring(0, 12) + "..." : h));
    }

    private void setBanner(String text, Color bg, Color fg) {
        SwingUtilities.invokeLater(() -> {
            lblBanner.setText("  " + text);
            lblBanner.setBackground(bg);
            lblBanner.setForeground(fg);
        });
    }

    private void startServerAndTrain() {
        btnStartServer.setEnabled(false);
        lblServerStatus.setText("● Đang bật...");
        String bindIp = NetworkUtils.extractIp((String) ipCombo.getSelectedItem());
        new Thread(() -> {
            try {
                System.setProperty("java.rmi.server.hostname", bindIp);
                coordinator = new CoordinatorImpl(this);
                coordinator.start(bindIp);

                long t0 = System.currentTimeMillis();
                MarkovTrainer.MarkovModel model = MarkovTrainer.trainFromFile("data/sample_passwords.txt");
                List<String> leaked = MarkovTrainer.loadTopWords("data/sample_passwords.txt", 5000, false);
                List<String> alpha = MarkovTrainer.loadTopWords("data/sample_passwords.txt", 2000, true);
                coordinator.setTrainedModel(model);
                coordinator.setWordlists(leaked, alpha);
                long ms = System.currentTimeMillis() - t0;

                SwingUtilities.invokeLater(() -> {
                    btnStartServer.setText("Đã bật");
                    lblServerStatus.setForeground(new Color(0, 135, 55));
                    lblServerStatus.setText("● ONLINE • " + model.getSampleCount() + " mẫu (" + ms + " ms)");
                    btnOpenLocalWorker.setEnabled(true);
                    btnRunFast.setEnabled(true);
                    btnRunFailover.setEnabled(true);
                    btnRunDemo10.setEnabled(true);
                    btnAbort.setEnabled(true);
                    refreshRankingsAndHistory();
                });
                onLog("Tự động huấn luyện xong mô hình Markov (" + model.getSampleCount() + " mẫu, " + ms + " ms)");
                setBanner("Server đã bật tại " + bindIp + " — Hãy kết nối các Máy phụ rồi bấm 1 nút Demo.",
                        new Color(220, 245, 228), new Color(15, 100, 40));
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnStartServer.setEnabled(true);
                    lblServerStatus.setForeground(Color.RED);
                    lblServerStatus.setText("● Lỗi");
                    JOptionPane.showMessageDialog(this, "Lỗi khởi động Server: " + ex.getMessage(),
                            "Lỗi", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void runSingleAudit(int iterations) {
        if (coordinator == null) return;
        String pw = txtPassword.getText();
        if (pw.isEmpty()) return;
        List<String> hints = Arrays.asList(txtHints.getText().split(","));
        boolean runAll = chkRunAll.isSelected();
        setBanner(iterations > 1
                ? "ĐANG DEMO CHỊU LỖI (2000 vòng)... Hãy thử tắt ngang 1 Máy phụ hoặc ngắt Wi-Fi máy kia!"
                : "ĐANG DÒ SONG SONG 5 CHIẾN THUẬT...",
                new Color(223, 238, 255), new Color(15, 70, 150));
        new Thread(() -> {
            try {
                coordinator.startAuditJob(pw, hints, iterations, runAll);
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, ex.getMessage()));
            }
        }).start();
    }

    private void runDemo10Suite() {
        if (coordinator == null) return;
        stopDemoSuite = false;
        btnRunDemo10.setEnabled(false);
        boolean runAll = chkRunAll.isSelected();
        setBanner("ĐANG CHẠY BỘ 10 MẬT KHẨU MẪU ĐỂ XẾP HẠNG...", new Color(223, 238, 255), new Color(15, 70, 150));
        new Thread(() -> {
            try {
                for (int i = 0; i < Protocol.DEMO_PASSWORDS.length && !stopDemoSuite; i++) {
                    String pw = Protocol.DEMO_PASSWORDS[i][0];
                    List<String> hints = Arrays.asList(Protocol.DEMO_PASSWORDS[i][1].split(","));
                    onLog("=== Bộ 10 mật khẩu mẫu [" + (i + 1) + "/10]: " + pw + " ===");
                    coordinator.startAuditJob(pw, hints, 50, runAll);
                    Thread.sleep(1500);
                }
            } catch (Exception ex) {
                onLog("Lỗi chạy bộ mẫu: " + ex.getMessage());
            } finally {
                SwingUtilities.invokeLater(() -> {
                    btnRunDemo10.setEnabled(true);
                    refreshRankingsAndHistory();
                    if (!stopDemoSuite) tabs.setSelectedIndex(1);
                });
            }
        }).start();
    }

    private void refreshRankingsAndHistory() {
        new Thread(() -> {
            try {
                List<Object[]> ranks = dao.getStrategyRankings();
                List<Object[]> hist = dao.getRecentJobs(20);
                SwingUtilities.invokeLater(() -> {
                    rankingModel.setRowCount(0);
                    for (Object[] r : ranks) rankingModel.addRow(r);
                    historyModel.setRowCount(0);
                    for (Object[] h : hist) historyModel.addRow(h);
                });
            } catch (Exception ignored) {}
        }).start();
    }

    @Override
    public void onLog(String message) {
        if (message != null && message.contains("CHUYEN GIAO")) {
            setBanner("PHÁT HIỆN MẤT KẾT NỐI — ĐÃ CHUYỂN GIAO CHIẾN THUẬT SANG MÁY KHÁC!",
                    new Color(255, 236, 204), new Color(165, 75, 0));
        }
        String ts = new SimpleDateFormat("HH:mm:ss").format(new Date());
        SwingUtilities.invokeLater(() -> {
            lblFooterLog.setText("  [" + ts + "] " + message);
            logArea.append("[" + ts + "] " + message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public void onWorkersChanged(List<Object[]> workerRows) {
        SwingUtilities.invokeLater(() -> {
            workerModel.setRowCount(0);
            for (Object[] r : workerRows) {
                // Keep 4 clean columns: WorkerID, Address, Status, CurrentStrategy
                workerModel.addRow(new Object[]{r[0], r[2], r[3], r[4]});
            }
        });
    }

    @Override
    public void onStrategiesChanged(List<Object[]> strategyRows) {
        SwingUtilities.invokeLater(() -> {
            strategyModel.setRowCount(0);
            for (Object[] r : strategyRows) {
                // Keep 7 clean columns: Strategy, Worker, Attempt, Status, Attempts, Duration, Speed
                strategyModel.addRow(new Object[]{r[0], r[1], r[2], r[3], String.format("%,d", ((Number) r[4]).longValue()), r[5], r[6]});
            }
        });
    }

    @Override
    public void onJobCompleted(String jobId, String status, String foundPassword, String winningStrategy, long durationMs) {
        onLog("KẾT THÚC " + jobId + " | " + status + " | Kết quả: " + (foundPassword != null ? foundPassword : "-") + " (" + durationMs + " ms)");
        if ("CRACKED".equals(status) && foundPassword != null) {
            setBanner("TÌM THẤY: " + foundPassword + "   |   Chiến thuật thắng: " + winningStrategy + "   |   Thời gian: " + durationMs + " ms",
                    new Color(209, 242, 219), new Color(15, 100, 40));
        } else if ("ABORTED".equals(status)) {
            setBanner("Đã dừng khẩn cấp phiên " + jobId, new Color(242, 243, 245), new Color(80, 80, 80));
        } else {
            setBanner("Không tìm thấy mật khẩu trong 5 chiến thuật (" + durationMs + " ms)",
                    new Color(253, 232, 232), new Color(160, 30, 30));
        }
        refreshRankingsAndHistory();
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new CoordinatorGUI().setVisible(true));
    }
}
