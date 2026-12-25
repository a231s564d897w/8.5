package io.github.hyeokyoo.tabqp;

public final class MultiSimSpanPolicyHostTest {
    public static void main(String[] args) {
        for (int columns = 4; columns <= 8; columns++) {
            require(MultiSimSpanPolicy.defaultWidth(columns) == 4,
                    "wider grid must retain Samsung's native four-column Multi-SIM default");
        }
        require(MultiSimSpanPolicy.restoreSavedWidth(4, 3, 5) == 4,
                "saved three-of-four span should scale to four-of-five");
        require(MultiSimSpanPolicy.restoreSavedWidth(5, 5, 6) == 6,
                "a deliberately saved full-width span should remain full width");
        require(MultiSimSpanPolicy.restoreSavedWidth(5, 1, 8) == 4,
                "one-column saved span must fail closed to the native default");
        require(MultiSimSpanPolicy.restoreSavedWidth(5, 2, 8) == 4,
                "two-column saved span must fail closed to the native default");
        require(MultiSimSpanPolicy.restoreSavedWidth(99, 99, 5) == 4,
                "invalid sidecar must fall back to native four-column default");
        require(MultiSimSpanPolicy.restoreSavedWidth(5, 0, 8) == 4,
                "invalid zero-width sidecar must fail closed to native default");
        System.out.println("MultiSimSpanPolicyHostTest: 7 groups / 12 assertions passed");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
