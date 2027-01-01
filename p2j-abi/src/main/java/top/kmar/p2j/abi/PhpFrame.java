package top.kmar.p2j.abi;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.utils.MathUtils;
import top.kmar.p2j.abi.values.IShareable;
import top.kmar.p2j.abi.values.ISlotContent;
import top.kmar.p2j.abi.values.LocalSlots;
import top.kmar.p2j.abi.values.PhpValue;

import java.util.Arrays;
import java.util.Objects;

/**
 * 一次函数调用负责释放的持有记录。每个独立局部槽登记一次，临时值按求值顺序入栈。
 * 函数退出时调用 {@link #close()}，同帧的异常处理只需回退临时栈。
 */
public final class PhpFrame extends LocalSlots implements AutoCloseable {

    private @Nullable IShareable[] temporaries = EMPTY;
    private int top;
    private boolean closed;

    public PhpFrame(int localCount) {
        super(localCount);
    }

    /** 在函数入口为指定编号创建唯一的局部槽。引用形参也有自己的槽。 */
    public PhpValue local(int index) {
        return new PhpValue(this, index);
    }

    /** 记录当前临时栈高度，供表达式结束或进入异常处理分支时使用。 */
    public int mark() {
        ensureOpen();
        return top;
    }

    /** 按值传参时保留求值结果，按引用传参时保留引用容器。 */
    public <T extends ISlotContent> T hold(T value) {
        ensureOpen();
        Objects.requireNonNull(value, "value");
        if (value instanceof IShareable counted) {
            if (top == temporaries.length) {
                //noinspection SuspiciousNameCombination
                int capacity = top == 0 ? 4 : MathUtils.increaseByHalf(top);
                temporaries = Arrays.copyOf(temporaries, capacity < 0 ? Integer.MAX_VALUE : capacity);
            }
            counted.share();
            temporaries[top++] = counted;
        }
        return value;
    }

    /** 释放标记之后的临时持有，保留已经完成的局部变量赋值。 */
    public void releaseTo(int mark) {
        ensureOpen();
        if (mark < 0 || mark > top) throw new IllegalArgumentException("Invalid temporary mark: " + mark);
        while (top > mark) {
            IShareable value = Objects.requireNonNull(temporaries[--top]);
            temporaries[top] = null;
            value.release();
        }
    }

    @Override
    public void close() {
        if (closed) return;
        releaseTo(0);
        releaseLocals();
        temporaries = EMPTY;
        closed = true;
    }

    @Override
    public void ensureOpen() {
        if (closed) throw new IllegalStateException("Frame is closed");
    }

}
