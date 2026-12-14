package strategy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class KeyboardWalkStrategy implements CrackingStrategy {
    private static final long serialVersionUID = 1L;

    private static final String[] LOWER_GRID = {
        "1234567890-=",
        "qwertyuiop[]",
        "asdfghjkl;'",
        "zxcvbnm,./"
    };
    private static final String[] SHIFT_GRID = {
        "!@#$%^&*()_+",
        "QWERTYUIOP{}",
        "ASDFGHJKL:\"",
        "ZXCVBNM<>?"
    };

    @Override
    public String getName() { return "KeyboardWalk"; }

    @Override
    public String getDescription() { return "Dò đường lướt bàn phím QWERTY + dãy số PIN 4-6 chữ số"; }

    @Override
    public StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress) {
        long start = System.currentTimeMillis();
        long attempts = 0;
        MarkovTrainer.HashHelper hasher = new MarkovTrainer.HashHelper(iterations);

        for (String candidate : generateWalks()) {
            if (attempts % 200 == 0) {
                if (cancelled.get()) return new StrategyOutcome(false, null, true, attempts, System.currentTimeMillis() - start);
                MarkovTrainer.emitProgress(progress, attempts, start);
            }
            attempts++;
            if (hasher.matches(candidate, targetHash)) {
                return new StrategyOutcome(true, candidate, false, attempts, System.currentTimeMillis() - start);
            }
        }

        // Numeric PIN sweep 0000..9999 and 000000..099999
        for (int i = 0; i < 10000; i++) {
            if (attempts % 200 == 0) {
                if (cancelled.get()) return new StrategyOutcome(false, null, true, attempts, System.currentTimeMillis() - start);
                MarkovTrainer.emitProgress(progress, attempts, start);
            }
            attempts++;
            String pin = String.format("%04d", i);
            if (hasher.matches(pin, targetHash)) {
                return new StrategyOutcome(true, pin, false, attempts, System.currentTimeMillis() - start);
            }
        }
        for (int i = 0; i < 100000; i++) {
            if (attempts % 200 == 0) {
                if (cancelled.get()) return new StrategyOutcome(false, null, true, attempts, System.currentTimeMillis() - start);
                MarkovTrainer.emitProgress(progress, attempts, start);
            }
            attempts++;
            String pin = String.format("%06d", i);
            if (hasher.matches(pin, targetHash)) {
                return new StrategyOutcome(true, pin, false, attempts, System.currentTimeMillis() - start);
            }
        }
        return new StrategyOutcome(false, null, false, attempts, System.currentTimeMillis() - start);
    }

    private List<String> generateWalks() {
        List<String> list = new ArrayList<>();
        list.add("1qaz@WSX");
        list.add("1qaz2wsx");
        list.add("qazwsx123");
        list.add("zaq12wsx");
        list.add("!QAZ2wsx");
        list.add("1q2w3e4r");
        list.add("qazwsxedc");

        int[][] dirs = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int r = 0; r < LOWER_GRID.length; r++) {
            for (int c = 0; c < LOWER_GRID[r].length(); c++) {
                for (int[] d : dirs) {
                    StringBuilder sbLower = new StringBuilder();
                    StringBuilder sbShift = new StringBuilder();
                    int nr = r, nc = c;
                    for (int step = 0; step < 9; step++) {
                        if (nr < 0 || nr >= LOWER_GRID.length || nc < 0 || nc >= LOWER_GRID[nr].length()) break;
                        sbLower.append(LOWER_GRID[nr].charAt(nc));
                        sbShift.append(SHIFT_GRID[nr].charAt(nc));
                        if (sbLower.length() >= 4) {
                            String w = sbLower.toString();
                            list.add(w);
                            list.add(sbShift.toString());
                            list.add(w + "123");
                            list.add(w + "!");
                        }
                        nr += d[0];
                        nc += d[1];
                    }
                }
            }
        }
        return list;
    }
}
