package strategy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class RuleMutationStrategy implements CrackingStrategy {
    private static final long serialVersionUID = 1L;

    private static final String[] CORE_WORDS = {
        "password", "admin", "vietnam", "welcome", "student", "dragon",
        "master", "sunshine", "football", "iloveyou", "monkey", "letmein", "danang"
    };

    private final List<String> baseWords;

    public RuleMutationStrategy() {
        this(List.of());
    }

    public RuleMutationStrategy(List<String> extraWords) {
        Set<String> merged = new LinkedHashSet<>();
        for (String w : CORE_WORDS) merged.add(w);
        if (extraWords != null) merged.addAll(extraWords);
        this.baseWords = new ArrayList<>(merged);
    }

    @Override
    public String getName() { return "RuleMutation"; }

    @Override
    public String getDescription() { return "Biến đổi từ điển thật theo quy tắc (l33t, viết hoa, đảo chuỗi, thêm hậu tố)"; }

    @Override
    public StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress) {
        long start = System.currentTimeMillis();
        long attempts = 0;
        MarkovTrainer.HashHelper hasher = new MarkovTrainer.HashHelper(iterations);
        String[] suffixes = {"", "!", "@", "123", "2026", "2025", "99"};

        for (String w : baseWords) {
            if (w.isEmpty()) continue;
            String cap = Character.toUpperCase(w.charAt(0)) + w.substring(1);
            String leet1 = toLeet(w);
            String leetCap = toLeet(cap);
            String partial1 = toPartialLeet(w);
            String partialCap = toPartialLeet(cap);
            String rev = new StringBuilder(w).reverse().toString();

            Set<String> variants = new LinkedHashSet<>();
            for (String base : new String[]{w, cap, leet1, leetCap, partial1, partialCap, rev}) {
                for (String suf : suffixes) {
                    variants.add(base + suf);
                }
            }
            for (String candidate : variants) {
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
        }
        return new StrategyOutcome(false, null, false, attempts, System.currentTimeMillis() - start);
    }

    private String toLeet(String s) {
        return s.replace('a', '@').replace('e', '3').replace('i', '1').replace('o', '0').replace('s', '$');
    }

    private String toPartialLeet(String s) {
        return s.replace('a', '@').replace('e', '3').replace('i', '1').replace('o', '0');
    }
}
