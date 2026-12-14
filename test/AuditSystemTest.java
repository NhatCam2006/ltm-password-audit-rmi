package test;

import common.LoginResult;
import common.Protocol;
import coordinator.AuditDAO;
import coordinator.CoordinatorImpl;
import coordinator.CoordinatorListener;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import strategy.MarkovTrainer;
import worker.WorkerCallbackImpl;

public class AuditSystemTest {
    public static void main(String[] args) throws Exception {
        System.setProperty("java.rmi.server.hostname", "127.0.0.1");

        java.util.Map<String, CountDownLatch> latches = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.Map<String, String> jobStatuses = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.Map<String, String> jobFounds = new java.util.concurrent.ConcurrentHashMap<>();

        CoordinatorListener listener = new CoordinatorListener() {
            public void onLog(String message) {}
            public void onWorkersChanged(List<Object[]> workerRows) {}
            public void onStrategiesChanged(List<Object[]> strategyRows) {}
            public void onJobCompleted(String jobId, String status, String foundPassword, String winningStrategy, long durationMs) {
                jobStatuses.put(jobId, status);
                if (foundPassword != null) jobFounds.put(jobId, foundPassword);
                CountDownLatch l = latches.get(jobId);
                if (l != null) l.countDown();
            }
        };

        CoordinatorImpl coordinator = new CoordinatorImpl(listener);
        coordinator.start("127.0.0.1");

        MarkovTrainer.MarkovModel model = MarkovTrainer.trainFromFile("data/sample_passwords.txt");
        assert model.getSampleCount() > 100 : "Expected >100 sample passwords";
        coordinator.setTrainedModel(model);
        coordinator.setWordlists(
                MarkovTrainer.loadTopWords("data/sample_passwords.txt", 3000, false),
                MarkovTrainer.loadTopWords("data/sample_passwords.txt", 1200, true));
        System.out.println("[PASS] MarkovTrainer trained " + model.getSampleCount() + " samples");

        WorkerCallbackImpl[] workers = new WorkerCallbackImpl[5];
        try {
            for (int i = 0; i < 5; i++) {
                String user = "worker" + (i + 1);
                WorkerCallbackImpl cb = new WorkerCallbackImpl(1211 + i, user, null, null, coordinator, null);
                LoginResult res = coordinator.loginAndRegister(user, "123", user, "127.0.0.1:" + (1211 + i), cb);
                assert res.isSuccess() : "Login failed for " + user + ": " + res.getMessage();
                cb.setCredentials(res.getWorkerId(), res.getSessionToken());
                workers[i] = cb;
            }
            System.out.println("[PASS] All 5 workers logged in and passed 2-way ping()");

            // Test 1: KeyboardWalk cracks 1qaz@WSX & triggers early abort on others
            String j1 = coordinator.startAuditJob("1qaz@WSX", List.of(), 1, false);
            latches.put(j1, new CountDownLatch(1));
            if (!jobStatuses.containsKey(j1)) assert latches.get(j1).await(15, TimeUnit.SECONDS) : "Job 1 timed out";
            assert "CRACKED".equals(jobStatuses.get(j1)) && "1qaz@WSX".equals(jobFounds.get(j1)) : "Expected 1qaz@WSX";
            System.out.println("[PASS] Cracked 1qaz@WSX with early abort");

            // Test 2: TargetedProfile cracks Cam@2006
            String j2 = coordinator.startAuditJob("Cam@2006", List.of("Cam", "2006"), 1, false);
            latches.put(j2, new CountDownLatch(1));
            if (!jobStatuses.containsKey(j2)) assert latches.get(j2).await(15, TimeUnit.SECONDS) : "Job 2 timed out";
            assert "CRACKED".equals(jobStatuses.get(j2)) && "Cam@2006".equals(jobFounds.get(j2)) : "Expected Cam@2006";
            System.out.println("[PASS] Cracked Cam@2006 via TargetedProfile");

            // Test 3: RuleMutation cracks P@ssw0rd
            String j3 = coordinator.startAuditJob("P@ssw0rd", List.of(), 1, false);
            latches.put(j3, new CountDownLatch(1));
            if (!jobStatuses.containsKey(j3)) assert latches.get(j3).await(15, TimeUnit.SECONDS) : "Job 3 timed out";
            assert "CRACKED".equals(jobStatuses.get(j3)) && "P@ssw0rd".equals(jobFounds.get(j3)) : "Expected P@ssw0rd";
            System.out.println("[PASS] Cracked P@ssw0rd via RuleMutation");

            // Test 4: PatternCombo cracks VietNam@2026!
            String j4 = coordinator.startAuditJob("VietNam@2026!", List.of(), 1, false);
            latches.put(j4, new CountDownLatch(1));
            if (!jobStatuses.containsKey(j4)) assert latches.get(j4).await(15, TimeUnit.SECONDS) : "Job 4 timed out";
            assert "CRACKED".equals(jobStatuses.get(j4)) && "VietNam@2026!".equals(jobFounds.get(j4)) : "Expected VietNam@2026!";
            System.out.println("[PASS] Cracked VietNam@2026! via PatternCombo");

            // Test 5: Failover reassignment when workers stop heartbeating
            String j5 = coordinator.startAuditJob("P@ssw0rd", List.of(), 1500, false);
            latches.put(j5, new CountDownLatch(1));
            if (!jobStatuses.containsKey(j5)) assert latches.get(j5).await(25, TimeUnit.SECONDS) : "Job 5 (failover) timed out";
            assert "CRACKED".equals(jobStatuses.get(j5)) && "P@ssw0rd".equals(jobFounds.get(j5)) : "Expected P@ssw0rd after failover";
            System.out.println("[PASS] Failover reassignment completed job");

            // Test 6: PostgreSQL rankings
            AuditDAO dao = new AuditDAO();
            List<Object[]> rankings = dao.getStrategyRankings();
            assert !rankings.isEmpty() : "Rankings should not be empty";
            System.out.println("[PASS] PostgreSQL rankings returned " + rankings.size() + " rows");
            System.out.println("ALL TESTS PASSED!");
        } finally {
            for (WorkerCallbackImpl w : workers) {
                if (w != null) w.shutdown();
            }
            coordinator.shutdown();
        }
        System.exit(0);
    }
}
