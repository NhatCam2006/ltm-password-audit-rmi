package strategy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class TargetedProfileStrategy implements CrackingStrategy {
    private static final long serialVersionUID = 1L;

    private final List<String> hints;

    public TargetedProfileStrategy(List<String> hints) {
        this.hints = hints != null ? new ArrayList<>(hints) : new ArrayList<>();
    }

    @Override
    public String getName() { return "TargetedProfile"; }

    @Override
    public String getDescription() { return "Phối hợp từ khóa gợi ý cá nhân (tên, năm sinh, trường, l33t, đảo ngược)"; }

    @Override
    public StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress) {
        long start = System.currentTimeMillis();
        long attempts = 0;
        MarkovTrainer.HashHelper hasher = new MarkovTrainer.HashHelper(iterations);
        Set<String> candidates = buildCandidates();

        for (String candidate : candidates) {
            if (attempts % 200 == 0) {
                if (cancelled.get()) {
                    return new StrategyOutcome(false, null, true, attempts, System.currentTimeMillis() - start);
                }
                MarkovTrainer.emitProgress(progress, attempts, start);
            }
            attempts++;
            if (hasher.matches(candidate, targetHash)) {
                return new StrategyOutcome(true, candidate, false, attempts, System.currentTimeMillis() - start);
            }
        }
        return new StrategyOutcome(false, null, false, attempts, System.currentTimeMillis() - start);
    }

    private Set<String> buildCandidates() {
        Set<String> out = new LinkedHashSet<>();
        List<String> tokens = new ArrayList<>();
        for (String h : hints) {
            String t = h == null ? "" : h.trim();
            if (t.isEmpty()) continue;
            tokens.add(t);
            tokens.add(t.toLowerCase());
            tokens.add(t.toUpperCase());
            tokens.add(Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase());
            tokens.add(t.replace('a', '@').replace('e', '3').replace('i', '1').replace('o', '0'));
        }
        if (tokens.isEmpty()) {
            tokens.add("vku");
            tokens.add("danang");
            tokens.add("2026");
        }
        String[] seps = {"", "@", "_", ".", "#", "!"};
        String[] tails = {"", "!", "@", "123", "2026", "2006"};

        for (String a : tokens) {
            out.add(a);
            out.add(new StringBuilder(a).reverse().toString());
            for (String b : tokens) {
                if (a.equalsIgnoreCase(b)) continue;
                for (String sep : seps) {
                    for (String tail : tails) {
                        out.add(a + sep + b + tail);
                    }
                }
            }
        }
        return out;
    }
}
