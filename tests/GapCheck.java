package local.codelock;

import java.util.BitSet;
import java.util.Random;

public final class GapCheck {
    private static final Random random = new Random(152);
    private static final String[] SYMBOLS = {"z", "h", "a", "a", "中", "文", " ", "\n", "😀", "𠮷"};

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void checkOne() {
        StringBuilder source = new StringBuilder();
        BitSet mask = new BitSet();
        int length = 1 + random.nextInt(80);
        for (int i = 0; i < length; i++) {
            int pos = source.length();
            source.append(SYMBOLS[random.nextInt(SYMBOLS.length)]);
            if (random.nextBoolean()) mask.set(pos, source.length());
        }
        Gaps g = new Gaps(source.toString());
        StringBuilder text = new StringBuilder(g.applyMask(mask));
        require(g.missing(text).equals(mask));

        // An IME changes the visible document several times before cancellation.
        int at = random.nextInt(text.length() + 1);
        if (at < text.length() && Character.isLowSurrogate(text.charAt(at))) at--;
        text.insert(at, "zhong");
        g.change(at, 0, "zhong", text);
        text.replace(at, at + 5, "zh");
        g.change(at, 5, "zh", text);
        text.delete(at, at + 2);
        g.change(at, 2, "", text);
        require(g.missing(text).equals(mask));

        int keys = 0;
        while (!mask.isEmpty()) {
            int caret = random.nextInt(text.length() + 1);
            int expected = -1;
            int first = -1;
            for (int i = 0, visible = 0; i < source.length(); i++) {
                if (!mask.get(i)) { visible++; continue; }
                if (first < 0) first = visible;
                if (visible >= caret) { expected = visible; break; }
            }
            int target = g.target(caret);
            require(target == (expected >= 0 ? expected : first));
            String insert = g.next(target);
            int start = g.sourceOffset(target);
            require(insert.equals(Character.toString(source.codePointAt(start))));
            mask.clear(start, start + insert.length());
            text.insert(target, insert);
            g.change(target, 0, insert, text);
            require(g.missing(text).equals(mask));
            require(++keys <= length);
        }
        require(g.target(0) == -1 && g.target(text.length()) == -1);
        require(g.source.contentEquals(text));
    }

    public static void main(String[] args) {
        for (int i = 0; i < 10000; i++) checkOne();
        System.out.println("PASS: 10000 random gap/IME/Unicode cases");
    }
}
