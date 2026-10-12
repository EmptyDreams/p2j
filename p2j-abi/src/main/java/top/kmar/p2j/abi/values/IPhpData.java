package top.kmar.p2j.abi.values;

/**
 * PHP 值的数据与类型行为；可变的变量值单元由 {@link PhpValue} 管理。
 *
 * <p>Java 的 equals/hashCode 用于 Java 值语义，不代表 PHP 的相等运算。
 * toString 用于可读表示，PHP 字符串转换使用 {@link #toPhpString()}。
 */
public interface IPhpData {

    /** PHP 显式布尔转换。 */
    boolean toBoolean();

    /** PHP 显式整数转换；尚未支持的转换必须明确抛出异常。 */
    long toLong();

    /** PHP 显式浮点转换。 */
    double toDouble();

    /** PHP 字符串转换，保留字节表示；具体字符串存储尚未实现。 */
    PhpString toPhpString();

    /**
     * 按 PHP 7.2 的 {@code <=>} 规则比较。
     *
     * <p>不保证满足 Java 排序比较器的契约，也不保证交换操作数后结果取反。
     */
    default int compare(IPhpData other) {
        return PhpComparison.compare(this, other);
    }

    /**
     * 普通赋值所用的数据拷贝，不修改当前值。
     *
     * <p>不可变值返回自身；对象和资源保留身份；数组返回共享底层存储的新句柄，
     * 后续写入时分离存储。调用方在 {@link PhpValue#set(IPhpData)} 之前执行此方法。
     */
    IPhpData copy();

}