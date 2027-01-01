package top.kmar.p2j.abi;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.exceptions.P2jInternalException;
import top.kmar.p2j.abi.utils.MathUtils;
import top.kmar.p2j.abi.values.IPhpData;
import top.kmar.p2j.abi.values.IRefCounted;
import top.kmar.p2j.abi.values.PhpNull;

import java.util.Arrays;
import java.util.Objects;

/**
 * 一次函数调用负责释放的持有记录。每个独立局部槽登记一次，临时值按求值顺序入栈。
 * 函数退出时调用 {@link #close()}，同帧的异常处理只需回退临时栈。
 */
public final class PhpFrame implements AutoCloseable {

    private static final IRefCounted[] EMPTY = new IRefCounted[0];

    private final int localCount;
    private @Nullable IRefCounted[] locals = EMPTY;
    private @Nullable IRefCounted[] temporaries = EMPTY;
    private int top;
    private boolean closed;

    public PhpFrame(int localCount) {
        if (localCount < 0) throw new IllegalArgumentException("Negative local count: " + localCount);
        this.localCount = localCount;
    }

    /** 右侧求值成功后更新槽的持有，写入基础值时释放旧持有。 */
    public void setLocal(int index, IPhpData value) {
        ensureOpen();
        Objects.checkIndex(index, localCount);
        Objects.requireNonNull(value, "value");
        IRefCounted next = value instanceof IRefCounted counted ? counted : null;
        if (locals.length == 0) {
            if (next == null) return;
            locals = new IRefCounted[localCount];
        }
        IRefCounted previous = locals[index];
        if (previous == next) return;
        if (next != null) next.share();
        locals[index] = next;
        if (previous != null) previous.release();
    }

    public void clearLocal(int index) {
        setLocal(index, PhpNull.INSTANCE);
    }

    /** 记录当前临时栈高度，供表达式结束或进入异常处理分支时使用。 */
    public int mark() {
        ensureOpen();
        return top;
    }

    /** 在实参求值处保留当前值，后续实参可以安全改写源槽。 */
    public <T extends IPhpData> T hold(T value) {
        ensureOpen();
        Objects.requireNonNull(value, "value");
        if (value instanceof IRefCounted counted) {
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
            IRefCounted value = Objects.requireNonNull(temporaries[--top]);
            temporaries[top] = null;
            value.release();
        }
    }

    @Override
    public void close() {
        if (closed) return;
        releaseTo(0);
        for (IRefCounted local : locals) {
            if (local != null) local.release();
        }
        locals = EMPTY;
        temporaries = EMPTY;
        closed = true;
    }

    private void ensureOpen() {
        if (closed) throw new P2jInternalException("Frame is closed");
    }

}