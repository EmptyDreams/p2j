package top.kmar.p2j.abi.values;

/**
 * 支持按值共享和写时复制的 PHP 数据。
 * 每个独立持有该值的变量槽或临时值登记一份持有，共享的引用容器只对内部数据登记一次。
 */
public interface IRefCounted extends IPhpData, IShareable {

    @Override
    IRefCounted share();

    @Override
    default IRefCounted forAssignment() {
        return this;
    }

    /** 恰有一份持有时返回 true，允许该持有方原地写入。 */
    boolean isExclusive();

}
