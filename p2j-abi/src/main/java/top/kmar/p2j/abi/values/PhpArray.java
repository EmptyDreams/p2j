package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

/** PHP 数组句柄；数组存储、元素操作和写时复制尚未实现。 */
public class PhpArray implements IPhpData {

    public int compare(PhpArray other) {
        return 0;
    }

    @Override
    public boolean toBoolean() {
        return false;
    }

    @Override
    public long toLong() {
        throw new UnsupportedOperationException("PHP array integer conversion is not implemented");
    }

    @Override
    public double toDouble() {
        throw new UnsupportedOperationException("PHP array float conversion is not implemented");
    }

    @Override
    public PhpString toPhpString() {
        throw new UnsupportedOperationException();
    }

    /**
     * 将返回共享底层数组存储的新句柄，写入时再分离。
     *
     * <p>分离需要保留 PHP 对象身份和引用语义，不是递归深拷贝。
     */
    @Override
    public PhpArray copy() {
        throw new UnsupportedOperationException("PHP array copy-on-write handles are not implemented");
    }

}