package presentation.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.awt.event.WindowFocusListener;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AccessFramePromotionFocusTest {
  @Test
  void focusRegainCallbackIsRegisteredAsAWindowFocusListener() {
    AtomicInteger focusEvents = new AtomicInteger();

    WindowFocusListener listener = AccessFrame.promotionFocusListener(focusEvents::incrementAndGet);
    listener.windowGainedFocus(null);

    assertInstanceOf(WindowFocusListener.class, listener);
    assertEquals(1, focusEvents.get());
  }
}
