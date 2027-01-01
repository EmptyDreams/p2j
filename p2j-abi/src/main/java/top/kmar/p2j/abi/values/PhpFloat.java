package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.values.string.PhpString;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/** 不可变的双精度 PHP 浮点数。 */
public final class PhpFloat implements IPhpData {

    private static final MathContext DEFAULT_STRING_PRECISION = new MathContext(14, RoundingMode.HALF_EVEN);

    private final double value;

    public PhpFloat(double value) {
        this.value = value;
    }

    public double value() {
        return value;
    }

    @Override
    public boolean toBoolean() {
        // TODO: PHP 8.5 的 NaN 显式布尔强转发出 E_WARNING。
        return value != 0.0;
    }

    @Override
    public long toLong() {
        // 上界必须写成 2^63：Long.MAX_VALUE 转为 double 后也等于 2^63。
        if (value >= -0x1.0p63 && value < 0x1.0p63) {
            return (long) value;
        }
        // TODO: PHP 8.5 对越界或非有限浮点数的显式整数强转发出 E_WARNING。
        if (!Double.isFinite(value)) {
            return 0;
        }
        double remainder = value % 0x1.0p64;
        if (remainder >= 0x1.0p63) {
            remainder -= 0x1.0p64;
        } else if (remainder < -0x1.0p63) {
            remainder += 0x1.0p64;
        }
        return (long) remainder;
    }

    @Override
    public double toDouble() {
        return value;
    }

    /** 按 PHP 默认的 precision=14 格式化。 */
    @Override
    public PhpString toPhpString() {
        return new PhpString(stringValue().getBytes(StandardCharsets.US_ASCII));
    }

    private String stringValue() {
        if (Double.isNaN(value)) {
            // TODO: PHP 8.5 的 NaN 字符串强转发出 E_WARNING。
            return "NAN";
        }
        if (Double.isInfinite(value)) {
            return value < 0 ? "-INF" : "INF";
        }
        if (value == 0.0) {
            return Double.doubleToRawLongBits(value) < 0 ? "-0" : "0";
        }

        // 从精确的二进制值舍入，避免先用 Java 的最短十进制表示舍入一次。
        BigDecimal decimal = new BigDecimal(value, DEFAULT_STRING_PRECISION).stripTrailingZeros();
        int exponent = decimal.precision() - decimal.scale() - 1;
        if (exponent >= DEFAULT_STRING_PRECISION.getPrecision() || exponent < -4) {
            BigDecimal mantissa = decimal.movePointLeft(exponent);
            String digits = mantissa.toPlainString();
            if (mantissa.scale() == 0) {
                digits += ".0";
            }
            return digits + (exponent >= 0 ? "E+" : "E") + exponent;
        }
        return decimal.toPlainString();
    }

    @Override
    public PhpFloat copy() {
        return this;
    }

    /** 与 Double.equals 一致的 Java 值语义，独立于 PHP 比较规则。 */
    @Override
    public boolean equals(@Nullable Object other) {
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
