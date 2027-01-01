package top.kmar.p2j.abi.values;

/** 变量槽可以直接保存 PHP 数据，也可以绑定到共享的引用容器。 */
public sealed interface ISlotContent permits IPhpData, PhpReference {

    /** 读取普通表达式可见的数据。 */
    IPhpData read();

    /** 写入数据并返回写入后应安装到槽中的内容。 */
    ISlotContent write(IPhpData value);

    /** 取得引用容器，接收它的槽或临时栈负责登记持有。 */
    PhpReference asReference();

}
