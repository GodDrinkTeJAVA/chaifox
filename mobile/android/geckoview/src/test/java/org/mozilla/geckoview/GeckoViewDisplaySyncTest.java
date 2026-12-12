/* Any copyright is dedicated to the Public Domain.
http://creativecommons.org/publicdomain/zero/1.0/ */

package org.mozilla.geckoview;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.View;
import androidx.core.view.WindowInsetsCompat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mozilla.gecko.SurfaceViewWrapper;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

@RunWith(RobolectricTestRunner.class)
public class GeckoViewDisplaySyncTest {
  private static class RecordingGeckoView extends GeckoView {
    final List<String> events = new ArrayList<>();

    RecordingGeckoView(final Context context) {
      super(context);
    }

    @Override
    void maybeSetActive(final boolean active) {
      events.add("maybeSetActive:" + active);
    }
  }

  private static class RecordingSession extends GeckoSession {
    final List<String> compositorEvents = new ArrayList<>();

    class RecordingCompositor extends Compositor {
      @Override
      public void onBoundsChanged(
          final int left, final int top, final int width, final int height) {
        compositorEvents.add("onBoundsChanged:" + width + "x" + height);
      }

      @Override
      public void setDynamicToolbarMaxHeight(final int height) {
        compositorEvents.add("setDynamicToolbarMaxHeight:" + height);
      }

      @Override
      public void setFixedBottomOffset(final int offset) {
        compositorEvents.add("setFixedBottomOffset:" + offset);
      }

      @Override
      public void onKeyboardHeightChanged(final int height) {
        compositorEvents.add("onKeyboardHeightChanged:" + height);
      }

      @Override
      public void syncResumeResizeCompositor(
          final int x,
          final int y,
          final int width,
          final int height,
          final Object surface,
          final Object surfaceControl) {
        compositorEvents.add("syncResumeResizeCompositor:" + width + "x" + height);
      }
    }

    RecordingSession() throws Exception {
      setSuperField(this, GeckoSession.class, "mCompositor", new RecordingCompositor());
    }
  }

  private static Object getDisplayObject(final GeckoView view) {
    return (Object) view.mDisplay;
  }

  private static void invokeDisplayMethod(
      final GeckoView view, final String name, final Class<?>[] paramTypes, final Object... args)
      throws Exception {
    final Object display = getDisplayObject(view);
    final Method method = display.getClass().getMethod(name, paramTypes);
    method.setAccessible(true);
    method.invoke(display, args);
  }

  private static void setField(final Object target, final String name, final Object value)
      throws Exception {
    final Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private static void setSuperField(
      final Object target, final Class<?> clazz, final String name, final Object value)
      throws Exception {
    final Field field = clazz.getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  @Test
  public void acquireSyncsWindowInsetsAndOrdersActivationBeforeSurfaceAndClipping()
      throws Exception {
    final RecordingGeckoView view = new RecordingGeckoView(RuntimeEnvironment.getApplication());
    final WindowInsetsCompat latestInsets = new WindowInsetsCompat.Builder().build();
    final GeckoDisplay display = mock(GeckoDisplay.class);
    final Surface surface = mock(Surface.class);
    final SurfaceViewWrapper wrapper = mock(SurfaceViewWrapper.class);
    final View surfaceView = new View(RuntimeEnvironment.getApplication());

    when(wrapper.getSurface()).thenReturn(surface);
    when(wrapper.getSurfaceControl()).thenReturn(null);
    when(wrapper.getWidth()).thenReturn(1080);
    when(wrapper.getHeight()).thenReturn(2400);
    when(wrapper.getView()).thenReturn(surfaceView);
    setSuperField(view, GeckoView.class, "mSurfaceWrapper", wrapper);

    doAnswer(
            invocation -> {
              view.events.add("windowInsetsChanged");
              return null;
            })
        .when(display)
        .windowInsetsChanged(any());
    doAnswer(
            invocation -> {
              view.events.add("surfaceChanged");
              return null;
            })
        .when(display)
        .surfaceChanged(any());
    doAnswer(
            invocation -> {
              view.events.add("setDynamicToolbarMaxHeight:" + invocation.getArgument(0));
              return null;
            })
        .when(display)
        .setDynamicToolbarMaxHeight(anyInt());
    doAnswer(
            invocation -> {
              view.events.add("setVerticalClipping:" + invocation.getArgument(0));
              return null;
            })
        .when(display)
        .setVerticalClipping(anyInt());

    view.setDynamicToolbarMaxHeight(360);
    view.setVerticalClipping(-120);
    setField(getDisplayObject(view), "mValid", true);
    invokeDisplayMethod(
        view,
        "onApplyWindowInsets",
        new Class<?>[] {View.class, WindowInsetsCompat.class},
        view,
        latestInsets);
    view.events.clear();

    invokeDisplayMethod(view, "acquire", new Class<?>[] {GeckoDisplay.class}, display);

    assertEquals(
        Arrays.asList(
            "windowInsetsChanged",
            "maybeSetActive:true",
            "surfaceChanged",
            "setDynamicToolbarMaxHeight:360",
            "setVerticalClipping:-120"),
        view.events);
  }

  @Test
  public void onSurfaceChangedWhenBecomingValidSyncsWindowInsetsAndVerticalClipping()
      throws Exception {
    final RecordingGeckoView view = new RecordingGeckoView(RuntimeEnvironment.getApplication());
    final WindowInsetsCompat latestInsets = new WindowInsetsCompat.Builder().build();
    final GeckoDisplay display = mock(GeckoDisplay.class);
    final Surface surface = mock(Surface.class);

    doAnswer(
            invocation -> {
              view.events.add("windowInsetsChanged");
              return null;
            })
        .when(display)
        .windowInsetsChanged(any());
    doAnswer(
            invocation -> {
              view.events.add("surfaceChanged");
              return null;
            })
        .when(display)
        .surfaceChanged(any());
    doAnswer(
            invocation -> {
              view.events.add("setDynamicToolbarMaxHeight:" + invocation.getArgument(0));
              return null;
            })
        .when(display)
        .setDynamicToolbarMaxHeight(anyInt());
    doAnswer(
            invocation -> {
              view.events.add("setVerticalClipping:" + invocation.getArgument(0));
              return null;
            })
        .when(display)
        .setVerticalClipping(anyInt());

    view.setDynamicToolbarMaxHeight(360);
    view.setVerticalClipping(-180);
    invokeDisplayMethod(
        view,
        "onApplyWindowInsets",
        new Class<?>[] {View.class, WindowInsetsCompat.class},
        view,
        latestInsets);
    invokeDisplayMethod(view, "acquire", new Class<?>[] {GeckoDisplay.class}, display);
    view.events.clear();

    invokeDisplayMethod(
        view,
        "onSurfaceChanged",
        new Class<?>[] {Surface.class, SurfaceControl.class, int.class, int.class},
        surface,
        null,
        1080,
        2400);

    assertEquals(
        Arrays.asList(
            "windowInsetsChanged",
            "maybeSetActive:true",
            "surfaceChanged",
            "setDynamicToolbarMaxHeight:360",
            "setVerticalClipping:-180"),
        view.events);
  }

  @Test
  public void keyboardResetFlushesDynamicToolbarWhenSurfaceHeightUnchanged() throws Exception {
    final RecordingSession session = new RecordingSession();
    setSuperField(session, GeckoSession.class, "mAttachedCompositor", true);
    setSuperField(session, GeckoSession.class, "mCompositorReady", true);
    setSuperField(session, GeckoSession.class, "mHeight", 2400);
    setSuperField(session, GeckoSession.class, "mDynamicToolbarMaxHeight", 360);
    setSuperField(session, GeckoSession.class, "mFixedBottomOffset", -360);
    setSuperField(session, GeckoSession.class, "mKeyboardHeight", 900);

    session.onKeyboardHeight(0);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);

    assertEquals(
        Arrays.asList(
            "onKeyboardHeightChanged:0",
            "setDynamicToolbarMaxHeight:0",
            "setDynamicToolbarMaxHeight:360",
            "setFixedBottomOffset:-360"),
        session.compositorEvents);
  }

  @Test
  public void keyboardResetSkipsFlushWhenSurfaceHeightChanges() throws Exception {
    final RecordingSession session = new RecordingSession();
    final Surface surface = mock(Surface.class);
    setSuperField(session, GeckoSession.class, "mAttachedCompositor", true);
    setSuperField(session, GeckoSession.class, "mCompositorReady", true);
    setSuperField(session, GeckoSession.class, "mHeight", 1500);
    setSuperField(session, GeckoSession.class, "mDynamicToolbarMaxHeight", 360);
    setSuperField(session, GeckoSession.class, "mKeyboardHeight", 900);

    session.onKeyboardHeight(0);
    session.onSurfaceChanged(
        new GeckoDisplay.SurfaceInfo.Builder(surface).size(1080, 2400).build());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);

    assertEquals(
        Arrays.asList(
            "onKeyboardHeightChanged:0",
            "syncResumeResizeCompositor:1080x2400",
            "onBoundsChanged:1080x2400"),
        session.compositorEvents);
  }
}
