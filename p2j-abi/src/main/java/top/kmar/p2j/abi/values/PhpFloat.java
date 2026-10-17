package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

/** 不可变的双精度 PHP 浮点数。 */
public final class PhpFloat implements IPhpData {

    private final double value;

    public PhpFloat(double value) {
        this.value = value;
    }

    public double value() {
        return value;
    }

    @Override
    public boolean toBoolean() {
        return value != 0.0;
    }

    @Override
    public long toLong() {
        // 上界必须写成 2^63：Long.MAX_VALUE 转为 double 后也等于 2^63。
        if (!Double.isFinite(value) || value < -0x1.0p63 || value >= 0x1.0p63) {
            // TODO: 实现 PHP 7.2 的越界及非有限浮点数转整数规则。
            throw new UnsupportedOperationException(
                    "PHP integer conversion of out-of-range or non-finite floats is not implemented");
        }
        return (long) value;
    }

    @Override
    public double toDouble() {
        return value;
    }

    @Override
    public PhpString toPhpString() {
        throw new UnsupportedOperationException();
    }

    @Override
    public PhpFloat copy() {
        return this;
    }

    /** 与 Double.equals 一致的 Java 值语义，独立于 PHP 比较规则。 */
    @Override
    public boolean equals(Object other) {
        return other instanceof PhpFloat that
                && Double.doubleToLongBits(value) == Double.doubleToLongBits(that.value);
    }

    @Override
    public int hashCode() {
        return Double.hashCode(value);
    }

    @Override
    public String toString() {
        return "PhpFloat[" + value + "]";
    }

}