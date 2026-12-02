package top.kmar.p2j.abi.values.string;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.exceptions.PhpTypeError;
import top.kmar.p2j.abi.values.IPhpData;
import top.kmar.p2j.abi.values.PhpFloat;
import top.kmar.p2j.abi.values.PhpInt;

import java.util.Objects;

/** 可变的 PHP 字节字符串 */
public class PhpString implements IPhpData {

    private final PhpStringBuffer buffer;

    public PhpString() {
        buffer = PhpStringBuffer.EMPTY_BUFFER;
    }

    public PhpString(byte[] bytes) {
        buffer = new PhpStringBuffer(bytes.clone());
    }

    public boolean isEmpty() {
        return buffer.isEmpty();
    }

    @Override
    public boolean toBoolean() {
        var size = buffer.size();
        return switch (size) {
            case 0 -> false;
            case 1 -> buffer.get(0) != '0';
            default -> true;
        };
    }

    /** 检测完整的 PHP 数字字符串，允许尾随 ASCII 空白。 */
    public boolean isNumeric() {
        return PhpStringNumeric.scan(buffer).isComplete(buffer);
    }

    /** 算术上下文的数字转换。无数字前缀时抛出 PHP TypeError。 */
    public IPhpData toNumber() {
        var parsed = PhpStringNumeric.scan(buffer);
        if (parsed.kind() == PhpStringNumeric.Kind.NONE) {
            throw new PhpTypeError("Cannot convert non-numeric string to a number");
        }
        // TODO: 数字前缀之后还有非空白内容时，报告 PHP E_WARNING。
        return numberFrom(parsed);
    }

    /** 完整数字字符串的值，供数字与字符串比较使用。 */
    public @Nullable IPhpData numericValue() {
        var parsed = PhpStringNumeric.scan(buffer);
        return parsed.isComplete(buffer) ? numberFrom(parsed) : null;
    }

    /** 静默转换字符串的数字前缀，供资源与字符串的比较使用。 */
    public IPhpData toNumberSilently() {
        return numberFrom(PhpStringNumeric.scan(buffer));
    }

    private IPhpData numberFrom(PhpStringNumeric.Parsed parsed) {
        return switch (parsed.kind()) {
            case NONE -> new PhpInt(0);
            case LONG -> new PhpInt(parsed.longValue());
            case DOUBLE -> new PhpFloat(parsed.toDouble(buffer));
        };
    }

    /** PHP 宽松比较，包含完整数字字符串判定和溢出回退规则。 */
    public int compareLoose(PhpString other) {
        Objects.requireNonNull(other, "other");
        return this == other ? 0 : PhpStringNumeric.compare(buffer, other.buffer);
    }

    /** 按无符号字节顺序比较。 */
    public int compareBytes(PhpString other) {
        return buffer.compareBytes(other.buffer);
    }

    @Override
    public long toLong() {
        var parsed = PhpStringNumeric.scan(buffer);
        return switch (parsed.kind()) {
            case NONE -> 0;
            case LONG -> parsed.longValue();
            case DOUBLE -> PhpStringNumeric.toLongCapped(parsed.toDouble(buffer));
        };
    }

    @Override
    public double toDouble() {
        return PhpStringNumeric.scan(buffer).toDouble(buffer);
    }

    @Override
    public PhpString toPhpString() {
        return this;
    }

    @Override
    public PhpString copy() {
        return this;
    }

}
