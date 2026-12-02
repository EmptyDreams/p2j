package top.kmar.p2j.abi.values.string;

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

    /** PHP 7.2 的完整数字字符串检测；尾随空白也会导致检测失败。 */
    public boolean isNumeric() {
        var parsed = PhpStringNumeric.scan(buffer);
        return parsed.kind() != PhpStringNumeric.Kind.NONE && parsed.end() == buffer.size();
    }

    /** 静默按数字前缀转换，仅返回 PhpInt 或 PhpFloat；无数字前缀返回整数零。 */
    public IPhpData toNumber() {
        var parsed = PhpStringNumeric.scan(buffer);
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