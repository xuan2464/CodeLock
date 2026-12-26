package local.codelock;

import com.intellij.openapi.editor.Caret;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.ScrollType;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.wm.StatusBar;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class GapInput {
    // Only reached for a mismatched map. The usual IME cancel/commit path
    // restores the exact positions synchronously in Gaps.change without I/O.
    static Gaps recover(Gaps gaps, Document doc) {
        if (gaps == null || !gaps.needsRecovery(doc.getTextLength())) return gaps;
        CharSequence text = doc.getCharsSequence();
        var file = FileDocumentManager.getInstance().getFile(doc);
        if (file != null && file.isInLocalFileSystem()) {
            Path path = file.toNioPath();
            for (Path root = path.getParent(); root != null; root = root.getParent()) {
                var files = Lock.roots.get(root);
                if (files == null) continue;
                String key = root.relativize(path).toString().replace('\\', '/');
                if (!gaps.source.equals(files.get(key))) continue;
                Path slot = Versions.slot(root, key);
                try {
                    if (Files.isRegularFile(slot) && gaps.restoreSaved(text, Versions.read(slot, gaps.source))) {
                        return gaps;
                    }
                } catch (IOException ignored) {
                    // A missing/stale saved mask must not overwrite the live document.
                }
                break;
            }
        }
        gaps.realign(text);
        return gaps;
    }

    // A Han character committed by the system IME has already gone through
    // candidate selection. Only start CodeLock's pinyin preview for ordinary keys.
    static boolean typed(Editor editor, int mode, boolean preview, char ch) {
        // PyCharm delivers supplementary IME characters as two UTF-16 events.
        // Let both events through unchanged in ordinary (unlocked) editors.
        if (Character.isHighSurrogate(ch)) return Lock.original(editor.getDocument()) != null;
        boolean committed = Character.isLowSurrogate(ch)
                || (ch > 127 && Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN);
        return Lock.step(editor, mode, preview && !committed);
    }

    // Called at the original Lock.step -> Lock.track site. The old insertion,
    // deletion, command, pinyin, and unlocked-file handling remain in Lock.
    static Gaps prepare(Document document, Editor editor, int mode) {
        Gaps gaps = Lock.track(document);
        if (gaps == null || mode != 0 || editor.isViewer() || !document.isWritable()) return gaps;
        if (gaps.suspended()) {
            Composition.cancel(editor);
            if (editor.getProject() != null) {
                StatusBar.Info.set("Code Lock：请先取消输入法组词或撤销与原文不符的修改。", editor.getProject());
            }
            return gaps;
        }
        var model = editor.getCaretModel();
        Caret caret = model.getPrimaryCaret();
        int target = gaps.target(caret.hasSelection() ? caret.getSelectionStart() : caret.getOffset());
        if (target < 0) return gaps;
        if (model.getCaretCount() > 1 || caret.hasSelection() || target != caret.getOffset()) {
            Composition.cancel(editor);
            model.removeSecondaryCarets();
            caret = model.getPrimaryCaret();
            caret.removeSelection();
            caret.moveToOffset(target);
            editor.getScrollingModel().scrollToCaret(ScrollType.RELATIVE);
        }
        return gaps;
    }
}
