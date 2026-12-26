package local.codelock;

import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.application.*;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.editor.actionSystem.TypedAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.vfs.LocalFileSystem;
import java.awt.event.InputMethodEvent;
import java.awt.font.TextHitInfo;
import java.nio.file.*;
import java.text.AttributedString;
import java.util.*;

/** Runs as a test-only appStarter in an isolated headless PyCharm instance. */
public class IdeCheck implements ApplicationStarter {
    private static final String SOURCE = "aB-cD!中文\nkeep\nendZ";
    private static final String NAME = "demo.txt";
    private static final Path ROOT = Path.of(System.getProperty("codelock.fixture"));
    private Document doc;
    private Editor editor;
    private int passed;

    public boolean isHeadless() { return true; }
    public int getRequiredModality() { return NOT_IN_EDT; }

    public void main(List<String> args) {
        try {
            Path path = Files.writeString(ROOT.resolve(NAME), SOURCE);
            Lock.roots.put(ROOT, Map.of(NAME, SOURCE));
            var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
            ApplicationManager.getApplication().invokeAndWait(() -> {
                doc = FileDocumentManager.getInstance().getDocument(file);
                var factory = EditorFactory.getInstance();
                editor = factory.createEditor(doc);
                try {
                    check(Lock.track(doc) != null, "tracking");
                    runTests();
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                } finally {
                    factory.releaseEditor(editor);
                }
            });
            check(Files.readString(path).equals(SOURCE), "disk file unchanged");
            System.out.println("PASS: " + passed + " IDE assertions");
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(2);
        }
    }

    private void check(boolean result, String label) {
        if (!result) throw new AssertionError(label + " (text=" + doc.getText() + ")");
        passed++;
    }

    private void gaps(int... offsets) throws Exception {
        var mask = new BitSet();
        for (int i : offsets) mask.set(i);
        Versions.writeMask(Versions.slot(ROOT, NAME), SOURCE, mask);
        check(Versions.switchAll(ROOT, null, false) == 1, "apply missing version");
        check(Lock.track(doc).missing(doc.getCharsSequence()).equals(mask), "exact gap positions");
    }

    private void ime(String text, int committed) {
        int pending = text.length() - committed;
        var component = editor.getContentComponent();
        var event = new InputMethodEvent(component, InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                text.isEmpty() ? null : new AttributedString(text).getIterator(), committed,
                pending == 0 ? null : TextHitInfo.leading(pending), null);
        component.dispatchEvent(event);
        check(event.isConsumed(), "IME event delivered");
    }

    private void type(char ch) {
        TypedAction.getInstance().actionPerformed(editor, ch, DataContext.EMPTY_CONTEXT);
    }

    private void edit(Runnable change) {
        WriteCommandAction.runWriteCommandAction(null, change);
    }

    private void runTests() throws Exception {
        var registry = Registry.get("editor.input.method.inlay");
        boolean original = registry.asBoolean();
        try {
            for (boolean inlay : new boolean[]{false, true}) {
                registry.setValue(inlay);
                gaps(1, 4);
                String before = doc.getText();
                for (String s : List.of("z", "zh", "zhong", "zh", "")) {
                    ime(s, 0);
                    if (!s.isEmpty() && !inlay) check(doc.getText().contains(s), "inline IME text");
                }
                check(before.equals(doc.getText()), "cancel pre-edit");
                type('x');
                check(doc.getText().equals(SOURCE.replace("D", "")), "switch to English after cancel");
                type('y');
                check(doc.getText().equals(SOURCE), "same line gap");
                System.out.println("PASS: cancel/English and same line, inlay=" + inlay);

                gaps(6, 7);
                ime("zhong", 0);
                ime("中文", 2);
                check(doc.getText().equals(SOURCE), "Chinese commit without second pinyin preview");
                check(editor.getUserData(Composition.ACTIVE) == null, "no stale preview");
                System.out.println("PASS: IME commit, inlay=" + inlay);

                gaps(1, 4, 6, 7, SOURCE.length() - 1);
                for (int i = 0; i < 20; i++) {
                    ime("ni", 0);
                    ime("", 0);
                }
                type('a');
                type('b');
                type('z');
                ime("zhong", 0);
                ime("中", 1);
                ime("w", 0);
                ime("", 0);
                type('w');
                Lock.step(editor, 0, false);
                type('x');
                check(doc.getText().equals(SOURCE), "mixed Chinese/English typing");
            }
        } finally {
            registry.setValue(original);
        }

        gaps(6, 7);
        type('x');
        check(editor.getUserData(Composition.ACTIVE) != null, "pinyin preview");
        Lock.step(editor, -1, false);
        check(editor.getUserData(Composition.ACTIVE) == null, "backspace cancels preview");
        for (int i = 0; i < 10; i++) type('x');
        check(doc.getText().equals(SOURCE), "built-in pinyin completion");
        type('x');
        check(doc.getText().equals(SOURCE), "completed file protected");

        gaps(1, 4, SOURCE.length() - 1);
        var carets = editor.getCaretModel();
        carets.moveToOffset(2);
        type('x');
        check(doc.getText().equals(SOURCE.replace("B","").replace("Z","")), "move off gap");
        Lock.step(editor, 0, false);
        check(doc.getText().equals(SOURCE.replace("B","")), "non-typing input and EOF");
        type('x');
        check(doc.getText().equals(SOURCE), "wrap to earlier gap");

        gaps(1);
        carets.getPrimaryCaret().setSelection(0, 3);
        type('x');
        check(doc.getText().equals(SOURCE), "selection preserved as text");
        gaps(4);
        carets.addCaret(editor.offsetToVisualPosition(0));
        check(carets.getCaretCount() == 2, "multiple carets setup");
        type('x');
        check(doc.getText().equals(SOURCE) && carets.getCaretCount() == 1, "single insertion");

        gaps(1, 4);
        String before = doc.getText();
        edit(() -> doc.insertString(1, "#"));
        type('x');
        check(doc.getText().equals("a#" + before.substring(1)), "unmatched text protected");
        edit(() -> doc.deleteString(1, 2));
        type('x');
        check(doc.getText().equals(SOURCE.replace("D","")), "recover after removal");
        Lock.step(editor, -1, false);
        check(doc.getText().equals(before), "delete remains functional");
        type('x');
        type('x');
        check(doc.getText().equals(SOURCE), "refill after backspace");
        gaps(1, 4);
        var history = com.intellij.openapi.command.undo.UndoManager.getGlobalInstance();
        var fileEditor = com.intellij.openapi.fileEditor.impl.text.TextEditorProvider.getInstance().getTextEditor(editor);
        type('x');
        check(history.isUndoAvailable(fileEditor), "undo available");
        history.undo(fileEditor);
        check(doc.getText().equals(before), "undo typed character");
        history.redo(fileEditor);
        check(doc.getText().equals(SOURCE.replace("D","")), "redo typed character");
        type('x');
        check(doc.getText().equals(SOURCE), "refill after redo");
        gaps(1, 4);
        check(!new Lock.Guard().maySaveDocument(doc, true), "save guard");
        check(Versions.switchAll(ROOT, null, true) == 1 && doc.getText().equals(SOURCE), "restore");
        check(new Lock.Guard().maySaveDocument(doc, true), "complete version can save");
        history.undo(fileEditor);
        check(doc.getText().equals(before), "undo switching to full version");
        type('x');
        type('x');
        check(doc.getText().equals(SOURCE), "resume after undoing full version");

        gaps(1, 4);
        doc.putUserData(Lock.STATE, null);
        type('a');
        type('b');
        check(doc.getText().equals(SOURCE), "reattach missing document");

        gaps(1, 4);
        ime("𠮷", 2);
        check(doc.getText().equals(SOURCE.replace("D", "")), "one IME code point per gap");
        type('x');
        check(doc.getText().equals(SOURCE), "resume after supplementary character");

        var factory = EditorFactory.getInstance();
        var free = factory.createEditor(factory.createDocument(""));
        try {
            TypedAction.getInstance().actionPerformed(free, 'Q', DataContext.EMPTY_CONTEXT);
            TypedAction.getInstance().actionPerformed(free, '你', DataContext.EMPTY_CONTEXT);
            check(free.getDocument().getText().equals("Q你"), "ordinary file input");
        } finally {
            factory.releaseEditor(free);
        }
    }
}
