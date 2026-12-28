package ademar.textlauncher.guardian;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class UsageEventAccumulatorTest {
    private static final String LEARNING_APP = "net.gcompris.full";
    private static final String GAME_APP = "com.kiloo.subwaysurf";
    private static final String TTS_APP = "com.google.android.tts";

    private UsageEventAccumulator newTracker(Set<String> approved, Set<String> protectedPackages) {
        return new UsageEventAccumulator(1_000L, approved, protectedPackages);
    }

    @Test
    public void totalsClosedAndCurrentForegroundSessionsWithoutDoubleCounting() {
        UsageEventAccumulator tracker = newTracker(
                Collections.singleton(LEARNING_APP),
                Collections.<String>emptySet()
        );

        tracker.accept(LEARNING_APP, 1_000L, true, false);
        assertEquals(500L, tracker.getTotalMillisAt(1_500L));
        assertEquals(800L, tracker.getTotalMillisAt(1_800L));

        tracker.accept(LEARNING_APP, 2_000L, false, true);
        assertEquals(1_000L, tracker.getTotalMillisAt(2_500L));
    }

    @Test
    public void clipsSessionsThatStartedBeforeTheLocalDay() {
        UsageEventAccumulator tracker = newTracker(
                Collections.singleton(LEARNING_APP),
                Collections.<String>emptySet()
        );

        tracker.accept(LEARNING_APP, 500L, true, false);
        assertEquals(400L, tracker.getTotalMillisAt(1_400L));

        tracker.accept(LEARNING_APP, 1_600L, false, true);
        assertEquals(600L, tracker.getTotalMillisAt(2_000L));
    }

    @Test
    public void switchingAppsClosesThePreviousApprovedSession() {
        Set<String> approved = new HashSet<>();
        approved.add(LEARNING_APP);
        approved.add(GAME_APP);
        UsageEventAccumulator tracker = newTracker(approved, Collections.<String>emptySet());

        tracker.accept(LEARNING_APP, 1_000L, true, false);
        tracker.accept(GAME_APP, 1_300L, true, false);
        tracker.accept(GAME_APP, 1_700L, false, true);

        assertEquals(700L, tracker.getTotalMillisAt(1_900L));
    }

    @Test
    public void ignoresUnapprovedAndProtectedSpeechPackages() {
        UsageEventAccumulator tracker = newTracker(
                Collections.singleton(LEARNING_APP),
                Collections.singleton(TTS_APP)
        );

        tracker.accept(TTS_APP, 1_000L, true, false);
        tracker.accept(TTS_APP, 1_400L, false, true);
        tracker.accept(GAME_APP, 1_500L, true, false);
        tracker.accept(GAME_APP, 1_900L, false, true);
        tracker.accept(LEARNING_APP, 2_000L, true, false);

        assertEquals(250L, tracker.getTotalMillisAt(2_250L));
    }

    @Test
    public void anUnapprovedForegroundAppStillClosesAnApprovedSession() {
        Set<String> approved = new HashSet<>();
        approved.add(LEARNING_APP);
        UsageEventAccumulator tracker = newTracker(approved, Collections.<String>emptySet());

        tracker.accept(LEARNING_APP, 1_000L, true, false);
        tracker.accept(GAME_APP, 1_200L, true, false);

        assertEquals(200L, tracker.getTotalMillisAt(1_900L));
    }
}
