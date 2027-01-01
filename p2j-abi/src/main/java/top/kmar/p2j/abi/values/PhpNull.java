package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.values.string.PhpString;

/** PHP null 的唯一数据实例；Java null 不表示合法的 PHP 值。 */
public final class PhpNull implements IPhpData {

    public static final PhpNull INSTANCE = new PhpNull();

    private PhpNull() {
    }

    @Override
    public boolean toBoolean() {
        return false;
    }

    @Override
    public long toLong() {
        return 0;
    }

    @Override
    public double toDouble() {
        return 0.0;
    }

    @Override
    public PhpString toPhpString() {
        throw new UnsupportedOperationException();
    }

    @Override
    public PhpNull copy() {
        return this;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PhpNull;
    }

    @Override
    public int hashCode() {
        return 0;
    }

    @Override
    public String toString() {
        return "PhpNull";
    }

}
