package io.github.hyeokyoo.tabqp;

public final class GridColumnsHostTest {
    public static void main(String[] args) {
        require(GridColumns.DEFAULT == 4, "stock width must remain four");
        for (int value = 4; value <= 8; value++) {
            require(GridColumns.clamp(value) == value, "supported width must remain selectable");
        }
        require(GridColumns.clamp(Integer.MIN_VALUE) == 4, "minimum must clamp to four");
        require(GridColumns.clamp(3) == 4, "three must clamp to four");
        require(GridColumns.clamp(9) == 8, "nine must clamp to eight");
        require(GridColumns.clamp(Integer.MAX_VALUE) == 8, "maximum must clamp to eight");
        System.out.println("GridColumnsHostTest: 6 assertions passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
