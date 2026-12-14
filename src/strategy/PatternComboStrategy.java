package strategy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class PatternComboStrategy implements CrackingStrategy {
    private static final long serialVersionUID = 1L;

    private static final String[] CORE_WORDS = {
        "Vietnam", "VietNam", "Admin", "Pass", "Password", "User", "Student",
        "Welcome", "Hello", "Danang", "DaNang", "Vku", "Master", "System"
    };
    private static final String[] SEPS = {"@", "#", "_", "", "$", "."};
    private static final String[] YEARS = {
        "2026", "2025", "2024", "2023", "2006", "2005", "2004", "123", "1234", "99", "01", "68", "88"
    };
    private static final String[] TAILS = {"", "!", "@", "#"};

    private final List<String> words;

    public PatternComboStrategy() {
        this(List.of());
    }

    public PatternComboStrategy(List<String> extraAlphaWords) {
        Set<String> merged = new LinkedHashSet<>();
        for (String w : CORE_WORDS) merged.add(w);
        if (extraAlphaWords != null) {
            for (String w : extraAlphaWords) {
                if (w != null && w.length() >= 3) {
                    merged.add(Character.toUpperCase(w.charAt(0)) + w.substring(1).toLowerCase());
                }
            }
        }
        this.words = new ArrayList<>(merged);
    }

    @Override
    public String getName() { return "PatternCombo"; }

    @Override
    public String getDescription() { return "Ghép khuôn cấu trúc (Chữ hoa + Từ thật + Ký tự đặc biệt + Năm/Số)"; }

    @Override
    public StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress) {
        long start = System.currentTimeMillis();
        long attempts = 0;
        MarkovTrainer.HashHelper hasher = new MarkovTrainer.HashHelper(iterations);

        for (String w : words) {
            for (String sep : SEPS) {
                for (String yr : YEARS) {
                    for (String tail : TAILS) {
                        if (attempts % 200 == 0) {
                            if (cancelled.get()) {
                                return new StrategyOutcome(false, null, true, attempts, System.currentTimeMillis() - start);
                            }
                            MarkovTrainer.emitProgress(progress, attempts, start);
                        }
                        attempts++;
                        String candidate = w + sep + yr + tail;
                        if (hasher.matches(candidate, targetHash)) {
                            return new StrategyOutcome(true, candidate, false, attempts, System.currentTimeMillis() - start);
                        }
                    }
                }
            }
        }
        return new StrategyOutcome(false, null, false, attempts, System.currentTimeMillis() - start);
    }
}
