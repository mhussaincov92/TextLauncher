package ademar.textlauncher;

import android.content.Context;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.guardian.GuardianPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.hasHint;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isFocusable;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;

@RunWith(AndroidJUnit4.class)
public final class GuardianAccessibilityTest {
    private static final String TEST_PARENT_PIN = "246810";

    @Before
    public void prepareParentSetup() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        new GuardianPreferences(context).setParentPin(TEST_PARENT_PIN);
    }

    @Test
    public void childLauncherHasNamedSearchParentAndAppControls() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.filter)).check(matches(allOf(
                    isDisplayed(),
                    hasContentDescription()
            )));
            onView(withId(R.id.open_parent_controls)).check(matches(allOf(
                    isDisplayed(),
                    isClickable(),
                    isFocusable(),
                    hasContentDescription()
            )));
            onView(withId(R.id.list)).check(matches(hasContentDescription()));
            onView(withId(R.id.clear_filter)).check(matches(hasContentDescription()));
        }
    }

    @Test
    public void parentControlsExposeAccessibilityAndSpeechSettings() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).check(matches(isDisplayed()));
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.accessibility_and_speech))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.open_accessibility_settings))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.open_text_to_speech_settings))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.test_current_speech_engine))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
        }
    }
}
