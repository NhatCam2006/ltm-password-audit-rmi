package worker;

import common.Protocol;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class WorkerMain {
    public static void main(String[] args) {
        String serverIp = "127.0.0.1";
        String selfIp = null;
        int port = Protocol.DEFAULT_WORKER_PORT;
        String user = "worker1";
        String pass = "123";
        boolean autoConnect = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--server-ip": if (i + 1 < args.length) serverIp = args[++i]; break;
                case "--self-ip": if (i + 1 < args.length) selfIp = args[++i]; break;
                case "--port": if (i + 1 < args.length) port = Integer.parseInt(args[++i]); break;
                case "--user": if (i + 1 < args.length) user = args[++i]; break;
                case "--pass": if (i + 1 < args.length) pass = args[++i]; break;
                case "--auto-connect": autoConnect = true; break;
                default: break;
            }
        }

        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignored) {}

        final String fServer = serverIp;
        final String fSelf = selfIp;
        final int fPort = port;
        final String fUser = user;
        final String fPass = pass;
        final boolean fAuto = autoConnect;

        SwingUtilities.invokeLater(() ->
            new WorkerGUI(fServer, fSelf, fPort, fUser, fPass, fAuto).setVisible(true)
        );
    }
}
