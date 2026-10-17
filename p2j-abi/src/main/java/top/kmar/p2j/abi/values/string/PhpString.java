package top.kmar.p2j.abi.values.string;

import top.kmar.p2j.abi.values.IPhpData;

/** 可变的 PHP 字节字符串 */
public class PhpString implements IPhpData {

    private PhpStringBuffer buffer;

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
            case 0 -> true;
            case 1 -> buffer.get(0) == '0';
            default -> false;
        };
    }

    /** PHP 宽松比较，包含完整数字字符串判定和溢出回退规则。 */
    public int compareLoose(PhpString other) {
        // TODO: 实现 PHP 7.2 的数字字符串比较，否则调用原始字节比较。
        throw new UnsupportedOperationException("PHP loose string comparison is not implemented");
    }

    @Override
    public long toLong() {

    }

    @Override
    public double toDouble() {

    }

    /** 同类型入口与 IPhpData.compare 保持相同的 PHP 比较语义。 */
    public int compare(PhpString other) {
        return compareLoose(other);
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