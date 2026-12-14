package strategy;

import common.Protocol;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MarkovTrainer {

    public static class MarkovModel implements Serializable {
        private static final long serialVersionUID = 1L;
        private final List<String> topStarts;
        private final List<String> topSuffixes;
        private final Map<String, List<Character>> transitions;
        private final int sampleCount;

        public MarkovModel(List<String> topStarts, List<String> topSuffixes,
                           Map<String, List<Character>> transitions, int sampleCount) {
            this.topStarts = topStarts;
            this.topSuffixes = topSuffixes;
            this.transitions = transitions;
            this.sampleCount = sampleCount;
        }

        public List<String> getTopStarts() { return topStarts; }
        public List<String> getTopSuffixes() { return topSuffixes; }
        public Map<String, List<Character>> getTransitions() { return transitions; }
        public int getSampleCount() { return sampleCount; }
    }

    public static final class HashHelper {
        private final MessageDigest md;
        private final int iterations;

        public HashHelper(int iterations) {
            try {
                this.md = MessageDigest.getInstance("SHA-256");
                this.iterations = Math.max(1, iterations);
            } catch (Exception e) {
                throw new IllegalStateException("SHA-256 unavailable", e);
            }
        }

        public boolean matches(String candidate, String targetHash) {
            byte[] bytes = candidate.getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < iterations; i++) {
                bytes = md.digest(bytes);
            }
            return Protocol.bytesToHex(bytes).equals(targetHash);
        }
    }

    private MarkovTrainer() {}

    public static MarkovModel trainFromFile(String filePath) throws Exception {
        Map<String, Integer> startCounts = new HashMap<>();
        Map<String, Integer> suffixCounts = new HashMap<>();
        Map<String, Map<Character, Integer>> transCounts = new HashMap<>();
        int lines = 0;

        try (BufferedReader br = new BufferedReader(new FileReader(filePath, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String pw = line.trim();
                if (pw.length() < 3 || pw.length() > 16) continue;
                lines++;
                String start = pw.substring(0, 2);
                startCounts.merge(start, 1, Integer::sum);

                // Learn trailing suffix habits (e.g. dragon123 -> 123, admin@123 -> @123)
                int idx = 0;
                while (idx < pw.length() && Character.isLetter(pw.charAt(idx))) idx++;
                if (idx >= 3 && idx < pw.length()) {
                    String suffix = pw.substring(idx);
                    if (suffix.length() <= 6) {
                        suffixCounts.merge(suffix, 1, Integer::sum);
                    }
                }

                for (int i = 0; i < pw.length() - 2; i++) {
                    String key = pw.substring(i, i + 2);
                    char next = pw.charAt(i + 2);
                    transCounts.computeIfAbsent(key, k -> new HashMap<>()).merge(next, 1, Integer::sum);
                }
            }
        }

        List<Map.Entry<String, Integer>> sortedStarts = new ArrayList<>(startCounts.entrySet());
        sortedStarts.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> topStarts = new ArrayList<>();
        for (int i = 0; i < Math.min(60, sortedStarts.size()); i++) {
            topStarts.add(sortedStarts.get(i).getKey());
        }

        List<Map.Entry<String, Integer>> sortedSuffixes = new ArrayList<>(suffixCounts.entrySet());
        sortedSuffixes.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> topSuffixes = new ArrayList<>();
        for (int i = 0; i < Math.min(300, sortedSuffixes.size()); i++) {
            topSuffixes.add(sortedSuffixes.get(i).getKey());
        }

        Map<String, List<Character>> topTransitions = new HashMap<>();
        for (Map.Entry<String, Map<Character, Integer>> entry : transCounts.entrySet()) {
            List<Map.Entry<Character, Integer>> chars = new ArrayList<>(entry.getValue().entrySet());
            chars.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            List<Character> top = new ArrayList<>();
            for (int i = 0; i < Math.min(5, chars.size()); i++) {
                top.add(chars.get(i).getKey());
            }
            topTransitions.put(entry.getKey(), top);
        }
        return new MarkovModel(topStarts, topSuffixes, topTransitions, lines);
    }

    public static List<String> loadTopWords(String filePath, int limit, boolean alphaOnly) {
        Set<String> words = new LinkedHashSet<>();
        try (BufferedReader br = new BufferedReader(new FileReader(filePath, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null && words.size() < limit) {
                String w = line.trim();
                if (w.length() < 3 || w.length() > 12) continue;
                if (alphaOnly && !w.matches("[a-zA-Z]+")) continue;
                words.add(w);
            }
        } catch (Exception ignored) {}
        return new ArrayList<>(words);
    }

    public static void emitProgress(CrackingStrategy.ProgressListener progress, long attempts, long startMs) {
        if (progress != null) {
            long elapsed = System.currentTimeMillis() - startMs;
            double speed = elapsed > 0 ? (attempts * 1000.0 / elapsed) : attempts;
            progress.onProgress(attempts, elapsed, speed);
        }
    }
}
