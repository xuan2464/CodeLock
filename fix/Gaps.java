package local.codelock;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Deque;

/** UTF-16 positions of the visible characters in the locked source. */
final class Gaps {
    final String source;
    private final int[] index;
    private int size;
    private boolean suspended;
    private boolean triedRecovery;
    private record Cut(int at, int[] positions) {}
    private final Deque<Cut> cuts = new ArrayDeque<>();

    Gaps(String source) {
        this.source = source;
        index = new int[source.length()];
        reset();
    }

    private void reset() {
        size = index.length;
        Arrays.setAll(index, i -> i);
        cuts.clear();
        suspended = false;
    }

    boolean suspended() {
        return suspended;
    }

    // Reopening a partial document or undoing a version switch can restore
    // multiple non-contiguous gaps in a single document event.
    boolean needsRecovery(int length) {
        if (!suspended || triedRecovery || length >= source.length()) return false;
        triedRecovery = true;
        return true;
    }

    boolean restoreSaved(CharSequence text, BitSet mask) {
        if (mask.length() > source.length() || source.length() - mask.cardinality() != text.length()) {
            return false;
        }
        int at = 0;
        for (int i = 0; i < source.length(); i++) {
            if (!mask.get(i) && source.charAt(i) != text.charAt(at++)) return false;
        }
        applyMask(mask);
        return true;
    }

    // Rebuild only if all remaining characters occur in source order. Preserve
    // unmodified prefix and suffix positions around the changed region.
    boolean realign(CharSequence text) {
        int n = text.length();
        if (n >= source.length()) return false;
        int left = 0;
        while (left < Math.min(n, size) && text.charAt(left) == source.charAt(index[left])) left++;
        int tail = 0;
        while (tail < Math.min(n, size) - left &&
                text.charAt(n - tail - 1) == source.charAt(index[size - tail - 1])) tail++;
        int start = sourceOffset(left), end = right(size - tail);
        int[] middle = new int[n - left - tail];
        for (int i = 0; i < middle.length; i++) {
            while (start < end && source.charAt(start) != text.charAt(left + i)) start++;
            if (start == end) return false;
            middle[i] = start++;
        }
        System.arraycopy(index, size - tail, index, n - tail, tail);
        System.arraycopy(middle, 0, index, left, middle.length);
        size = n;
        cuts.clear();
        suspended = false;
        return true;
    }

    int sourceOffset(int at) {
        return at == 0 ? 0 : index[at - 1] + 1;
    }

    private int right(int at) {
        return at == size ? source.length() : index[at];
    }

    String next(int at) {
        if (suspended || at < 0 || at > size) return "";
        int start = sourceOffset(at), end = right(at);
        if (start >= end) return "";
        return source.substring(start, Math.min(end, source.offsetByCodePoints(start, 1)));
    }

    int nextGapAfter(int at) {
        if (suspended || at < 0 || at >= size) return -1;
        // index[i] - i counts missing units through this position and never decreases.
        int missing = index[at] - at;
        if (missing == source.length() - size) return -1;
        int lo = at + 1, hi = size;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (index[mid] - mid > missing) hi = mid;
            else lo = mid + 1;
        }
        return lo;
    }

    int target(int at) {
        if (!next(at).isEmpty()) return at;
        int forward = nextGapAfter(at);
        if (forward >= 0 || at == 0) return forward;
        return next(0).isEmpty() ? nextGapAfter(0) : 0;
    }

    private boolean matches(CharSequence text) {
        if (text.length() != size) return false;
        for (int i = 0; i < size; i++) {
            if (source.charAt(index[i]) != text.charAt(i)) return false;
        }
        return true;
    }

    BitSet missing(CharSequence text) {
        if (suspended || !matches(text)) {
            throw new IllegalStateException("当前内容与锁定原文不匹配，请先结束输入法组词或撤销额外的编辑。");
        }
        BitSet mask = new BitSet(source.length());
        mask.set(0, source.length());
        for (int i = 0; i < size; i++) mask.clear(index[i]);
        return mask;
    }

    String applyMask(BitSet mask) {
        if (mask.length() > source.length()) throw new IllegalArgumentException("缺失位置超出原文。");
        cuts.clear();
        suspended = false;
        size = 0;
        StringBuilder result = new StringBuilder(source.length());
        for (int i = 0; i < source.length(); i++) {
            if (!mask.get(i)) {
                index[size++] = i;
                result.append(source.charAt(i));
            }
        }
        return result.toString();
    }

    // A deletion can span several gaps. Undo must put each character back at
    // its original position, even when that position is not the next gap.
    private boolean restores(Cut cut, int at, int start, int end, String value) {
        if (cut == null || cut.at != at || cut.positions.length != value.length()) return false;
        int[] positions = cut.positions;
        if (positions[0] < start || positions[positions.length - 1] >= end) return false;
        if (positions[0] != start && value.equals(next(at))) return false;
        for (int i = 0; i < positions.length; i++) {
            if (source.charAt(positions[i]) != value.charAt(i)) return false;
        }
        return true;
    }

    void change(int at, int removed, String value, CharSequence text) {
        triedRecovery = false;
        if (source.length() == text.length() && source.contentEquals(text)) {
            reset();
            return;
        }
        if (suspended) {
            // Windows IMEs may insert, replace and finally erase pre-edit text.
            // Never guess repeated-character positions when the original map still fits.
            suspended = !matches(text);
            return;
        }
        int n = value.length();
        if (at < 0 || removed < 0 || at > size - removed || size - removed + n != text.length()) {
            suspended = !matches(text);
            return;
        }
        int start = sourceOffset(at), end = right(at + removed);
        boolean undo = n > 0 && removed == 0 && restores(cuts.peek(), at, start, end, value);
        // Validate before modifying either the live index or the undo stack.
        if (!undo && (n > end - start || !source.startsWith(value, start))) {
            suspended = true;
            return;
        }
        if (removed > 0) cuts.push(new Cut(at, Arrays.copyOfRange(index, at, at + removed)));
        System.arraycopy(index, at + removed, index, at + n, size - at - removed);
        if (undo) System.arraycopy(cuts.pop().positions, 0, index, at, n);
        else for (int i = 0; i < n; i++) index[at + i] = start + i;
        size += n - removed;
    }
}
