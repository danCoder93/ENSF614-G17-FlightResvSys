package presentation.access;

import business.application.promotion.PromotionService;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/** Modeless customer-facing view; notifies the controller only after becoming visible. */
public final class PromotionNotificationDialog implements PromotionNotificationController.View {
  private final Window owner;
  private JDialog dialog;
  private Runnable onVisible;
  private Runnable onDismissed;
  private boolean openCallbackPending;
  private boolean visibleCallbackSent;

  public PromotionNotificationDialog(Window owner) {
    this.owner = Objects.requireNonNull(owner, "owner");
  }

  @Override
  public boolean canShow() {
    return owner.isShowing()
        && (owner instanceof java.awt.Frame frame
            ? (frame.getExtendedState() & java.awt.Frame.ICONIFIED) == 0
            : true);
  }

  @Override
  public void show(
      PromotionService.PendingPromotion pending, Runnable onVisible, Runnable onDismissed) {
    requireEdt();
    Objects.requireNonNull(pending, "pending");
    closeCurrent(false);
    this.onVisible = Objects.requireNonNull(onVisible, "onVisible");
    this.onDismissed = Objects.requireNonNull(onDismissed, "onDismissed");
    openCallbackPending = true;
    visibleCallbackSent = false;

    JDialog next = new JDialog(owner, "Monthly Promotion", JDialog.ModalityType.MODELESS);
    next.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
    JPanel content = new JPanel(new BorderLayout(12, 12));
    content.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 16, 12, 16));
    content.add(new JLabel(pending.title()), BorderLayout.NORTH);
    JTextArea message = new JTextArea(pending.message(), 4, 36);
    message.setEditable(false);
    message.setLineWrap(true);
    message.setWrapStyleWord(true);
    message.setOpaque(false);
    message.setFocusable(false);
    content.add(new JScrollPane(message), BorderLayout.CENTER);
    JButton dismiss = new JButton("Close");
    dismiss.addActionListener(event -> dismissCurrent());
    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    actions.add(dismiss);
    content.add(actions, BorderLayout.SOUTH);
    next.setContentPane(content);
    next.pack();
    next.setLocationRelativeTo(owner);
    next.addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowOpened(WindowEvent event) {
            confirmVisible(next);
          }

          @Override
          public void windowClosing(WindowEvent event) {
            dismiss(next);
          }

          @Override
          public void windowClosed(WindowEvent event) {
            if (dialog == next) {
              dialog = null;
              openCallbackPending = false;
              notifyDismissed();
            }
          }
        });
    dialog = next;
    next.setVisible(true);
    SwingUtilities.invokeLater(() -> confirmVisible(next));
  }

  @Override
  public void close() {
    requireEdt();
    closeCurrent(true);
  }

  private void confirmVisible(JDialog candidate) {
    requireEdt();
    if (dialog != candidate || !openCallbackPending || visibleCallbackSent) {
      return;
    }
    if (!candidate.isShowing()) {
      return;
    }
    if (!canShow()) {
      dialog = null;
      candidate.setVisible(false);
      candidate.dispose();
      notifyDismissedIfPending();
      return;
    }
    visibleCallbackSent = true;
    openCallbackPending = false;
    onVisible.run();
  }

  private void dismissCurrent() {
    closeCurrent(true);
  }

  private void dismiss(JDialog candidate) {
    if (dialog == candidate) {
      closeCurrent(true);
    }
  }

  private void closeCurrent(boolean notifyDismissed) {
    JDialog closing = dialog;
    dialog = null;
    if (closing != null) {
      openCallbackPending = false;
      closing.dispose();
      if (notifyDismissed) {
        notifyDismissed();
      }
    } else if (notifyDismissed) {
      notifyDismissedIfPending();
    }
  }

  private void notifyDismissedIfPending() {
    if (openCallbackPending) {
      openCallbackPending = false;
      notifyDismissed();
    }
  }

  private void notifyDismissed() {
    Runnable callback = onDismissed;
    onDismissed = null;
    onVisible = null;
    if (callback != null) {
      callback.run();
    }
  }

  private static void requireEdt() {
    if (!SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("Promotion dialog must be used on the event-dispatch thread");
    }
  }
}
