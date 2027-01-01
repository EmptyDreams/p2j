package top.kmar.p2j.abi.values;

/** 变量槽和临时栈可以持有的共享数据或引用容器。 */
public interface IShareable {

    /** 登记一份持有并返回当前对象。 */
    IShareable share();

    /** 释放一份已登记的持有。 */
    void release();

    /** 独立槽和引用容器换值时，先取得新持有，再释放旧持有。 */
    static void replace(ISlotContent previous, ISlotContent next) {
        if (previous == next) return;
        if (next instanceof IShareable incoming) incoming.share();
        if (previous instanceof IShareable outgoing) outgoing.release();
    }

}
