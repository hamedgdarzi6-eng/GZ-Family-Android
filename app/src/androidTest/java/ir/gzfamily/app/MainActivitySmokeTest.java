package ir.gzfamily.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

@RunWith(AndroidJUnit4.class)
public class MainActivitySmokeTest {

    @Test
    public void appLaunchesAndRemainsResumed() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                assertNotNull(activity.getWindow());
                assertNotNull(activity.findViewById(android.R.id.content));
                assertFalse(activity.isFinishing());
                assertFalse(activity.isDestroyed());
            });
        }
    }

    @Test
    public void notificationsScreenOpensAndRendersCachedItem() throws Exception {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                try {
                    String family = "emulator-test-family";
                    Field familyId = MainActivity.class.getDeclaredField("familyId");
                    familyId.setAccessible(true);
                    familyId.set(activity, family);
                    Field userId = MainActivity.class.getDeclaredField("userId");
                    userId.setAccessible(true);
                    userId.set(activity, "emulator-test-user");

                    activity.getSharedPreferences("gz_family_native", 0).edit()
                            .putString("gz_offline_" + family + "_notifications",
                                    "[{\"id\":\"notice-1\",\"title\":\"اعلان آزمایشی\","
                                    + "\"message\":\"نمایش اعلان درست است\","
                                    + "\"created_at\":\"2026-12-31T12:00:00Z\",\"read_at\":null}]")
                            .apply();

                    Method showPage = MainActivity.class.getDeclaredMethod("showPage", String.class);
                    showPage.setAccessible(true);
                    showPage.invoke(activity, "notifications");
                } catch (Exception e) {
                    throw new AssertionError("Could not open notifications screen", e);
                }
            });

            Thread.sleep(2500L);
            scenario.onActivity(activity -> {
                assertFalse(activity.isFinishing());
                assertFalse(activity.isDestroyed());
                View root = activity.findViewById(android.R.id.content);
                assertNotNull(root);
                assertTrue("Cached notification title should be visible",
                        containsText(root, "اعلان آزمایشی"));
            });
        }
    }

    private static boolean containsText(View view, String expected) {
        if (view instanceof TextView
                && expected.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), expected)) return true;
            }
        }
        return false;
    }
}
