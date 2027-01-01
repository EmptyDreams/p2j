package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.values.string.PhpString;

/** 不可变的 PHP 布尔值。 */
public final class PhpBoolean implements IPhpData {

    public static final PhpBoolean FALSE = new PhpBoolean(false);
    public static final PhpBoolean TRUE = new PhpBoolean(true);

    private final boolean value;

    private PhpBoolean(boolean value) {
        this.value = value;
    }

    public static PhpBoolean valueOf(boolean value) {
        return value ? TRUE : FALSE;
    }

    public boolean value() {
        return value;
    }

    @Override
    public boolean toBoolean() {
        return value;
    }

    @Override
    public long toLong() {
        return value ? 1 : 0;
    }

    @Override
    public double toDouble() {
        return value ? 1.0 : 0.0;
    }

    @Override
    public PhpString toPhpString() {
        throw new UnsupportedOperationException();
    }

    @Override
    public PhpBoolean copy() {
        return this;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PhpBoolean that && value == that.value;
    }

    @Override
    public int hashCode() {
        return Boolean.hashCode(value);
    }

    @Override
    public String toString() {
        return "PhpBoolean[" + value + "]";
    }

}
