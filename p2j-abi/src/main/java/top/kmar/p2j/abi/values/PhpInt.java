package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.values.string.PhpString;

import java.nio.charset.StandardCharsets;

/** 不可变的 64 位 PHP 整数。 */
public final class PhpInt implements IPhpData {

    private final long value;

    public PhpInt(long value) {
        this.value = value;
    }

    public long value() {
        return value;
    }

    @Override
    public boolean toBoolean() {
        return value != 0;
    }

    @Override
    public long toLong() {
        return value;
    }

    @Override
    public double toDouble() {
        return value;
    }

    @Override
    public PhpString toPhpString() {
        return new PhpString(Long.toString(value).getBytes(StandardCharsets.US_ASCII));
    }

    @Override
    public PhpInt copy() {
        return this;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PhpInt that && value == that.value;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(value);
    }

    @Override
    public String toString() {
        return "PhpInt[" + value + "]";
    }

}
