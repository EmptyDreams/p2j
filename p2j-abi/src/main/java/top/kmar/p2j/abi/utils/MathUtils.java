package top.kmar.p2j.abi.utils;

public class MathUtils {

    private MathUtils() {
        throw new AssertionError();
    }

    public static int max(int a, int b, int c) {
        int max = a;
        if (b > max) max = b;
        if (c > max) max = c;
        return max;
    }

    /**
     * 将指定数加上一半（乘 1.5）
     */
    public static int increaseByHalf(int x) {
        return x + (x >> 1);
    }

}