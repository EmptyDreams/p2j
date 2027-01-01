package top.kmar.p2j.abi.values;

/**
 * 支持按值共享和写时复制的 PHP 数据。
 * 每个独立持有该值的变量槽或临时值登记一份持有，引用同一槽的多个名字只计一次。
 */
public interface IRefCounted extends IPhpData {

    /** 登记一份持有并返回当前对象。 */
    IRefCounted share();

    /** 释放一份已登记的持有。 */
    void release();

    /** 恰有一份持有时返回 true，允许该持有方原地写入。 */
    boolean isExclusive();

}
