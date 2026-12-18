package local.codelock;
import javax.swing.*;
import java.awt.*;
public final class SingleBar {
    public static void show(JLayeredPane pane, Component current, Object layer) {
        for (Component old : pane.getComponents()) {
            if (old instanceof CandidateBar && old != current) {
                Rectangle area = old.getBounds();
                pane.remove(old);
                pane.repaint(area);
            }
        }
        if (current.getParent() != pane) pane.add(current, layer);
        pane.revalidate();
        current.repaint();
    }
}
