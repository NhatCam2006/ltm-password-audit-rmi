package strategy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class MarkovModelStrategy implements CrackingStrategy {
    private static final long serialVersionUID = 1L;

    private final MarkovTrainer.MarkovModel model;
    private final List<String> hints;

    public MarkovModelStrategy(MarkovTrainer.MarkovModel model) {
        this(model, List.of());
    }

    public MarkovModelStrategy(MarkovTrainer.MarkovModel model, List<String> hints) {
        this.model = model;
        this.hints = hints != null ? new ArrayList<>(hints) : new ArrayList<>();
    }

    @Override
    public String getName() { return "MarkovModel"; }

    @Override
    public String getDescription() { return "Sinh mật khẩu theo xác suất chuyển tiếp ký tự & phần đuôi tự học từ 100k mẫu"; }

    @Override
    public StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress) {
        long start = System.currentTimeMillis();
        long[] attempts = {0};
        String[] found = {null};
        boolean[] aborted = {false};

        if (model == null || model.getTopStarts().isEmpty()) {
            return new StrategyOutcome(false, null, false, 0, System.currentTimeMillis() - start);
        }

        MarkovTrainer.HashHelper hasher = new MarkovTrainer.HashHelper(iterations);
        Map<String, List<Character>> trans = model.getTransitions();

        // Phase 1: Hints + learned trailing suffixes
        Set<String> seedVariants = new LinkedHashSet<>();
        for (String h : hints) {
            String t = h == null ? "" : h.trim();
            if (t.isEmpty()) continue;
            seedVariants.add(t);
            seedVariants.add(t.toLowerCase());
            seedVariants.add(Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase());
        }

        for (String variant : seedVariants) {
            if (checkCandidate(variant, targetHash, hasher, cancelled, progress, start, attempts, found, aborted)) {
                return buildOutcome(found[0], aborted[0], attempts[0], start);
            }
            for (String suffix : model.getTopSuffixes()) {
                if (checkCandidate(variant + suffix, targetHash, hasher, cancelled, progress, start, attempts, found, aborted)) {
                    return buildOutcome(found[0], aborted[0], attempts[0], start);
                }
            }
        }

        // Phase 2: Hint-seeded Markov continuation
        for (String variant : seedVariants) {
            if (variant.length() < 2) continue;
            dfs(new StringBuilder(variant), variant.length() + 5, 20000, trans,
                targetHash, hasher, cancelled, progress, start, attempts, found, aborted);
            if (found[0] != null || aborted[0]) {
                return buildOutcome(found[0], aborted[0], attempts[0], start);
            }
        }

        // Phase 3: Unconditioned Markov generation
        for (String prefix : model.getTopStarts()) {
            if (found[0] != null || aborted[0]) break;
            dfs(new StringBuilder(prefix), 9, 80000, trans,
                targetHash, hasher, cancelled, progress, start, attempts, found, aborted);
        }
        return buildOutcome(found[0], aborted[0], attempts[0], start);
    }

    private boolean checkCandidate(String candidate, String targetHash, MarkovTrainer.HashHelper hasher,
                                   AtomicBoolean cancelled, ProgressListener progress, long startMs,
                                   long[] attempts, String[] found, boolean[] aborted) {
        if (attempts[0] % 200 == 0) {
            if (cancelled.get()) {
                aborted[0] = true;
                return true;
            }
            MarkovTrainer.emitProgress(progress, attempts[0], startMs);
        }
        attempts[0]++;
        if (hasher.matches(candidate, targetHash)) {
            found[0] = candidate;
            return true;
        }
        return false;
    }

    private StrategyOutcome buildOutcome(String found, boolean aborted, long attempts, long startMs) {
        return new StrategyOutcome(found != null, found, aborted, attempts, System.currentTimeMillis() - startMs);
    }

    private void dfs(StringBuilder sb, int maxLen, long maxAttempts, Map<String, List<Character>> trans,
                     String targetHash, MarkovTrainer.HashHelper hasher, AtomicBoolean cancelled,
                     ProgressListener progress, long startMs, long[] attempts, String[] found, boolean[] aborted) {
        if (found[0] != null || aborted[0]) return;
        if (sb.length() >= 4) {
            if (checkCandidate(sb.toString(), targetHash, hasher, cancelled, progress, startMs, attempts, found, aborted)) {
                return;
            }
        }
        if (sb.length() >= maxLen || attempts[0] >= maxAttempts) return;

        String key = sb.substring(sb.length() - 2);
        List<Character> nextChars = trans.get(key);
        if (nextChars == null) return;
        int branchLimit = sb.length() < 5 ? Math.min(4, nextChars.size()) : Math.min(3, nextChars.size());
        for (int i = 0; i < branchLimit; i++) {
            sb.append(nextChars.get(i));
            dfs(sb, maxLen, maxAttempts, trans, targetHash, hasher, cancelled, progress, startMs, attempts, found, aborted);
            sb.deleteCharAt(sb.length() - 1);
            if (found[0] != null || aborted[0]) return;
        }
    }
}
