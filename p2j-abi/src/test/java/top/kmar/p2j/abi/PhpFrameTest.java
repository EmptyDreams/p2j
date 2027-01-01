package top.kmar.p2j.abi;

import org.junit.jupiter.api.Test;
import top.kmar.p2j.abi.exceptions.PhpException;
import top.kmar.p2j.abi.values.ISlotContent;
import top.kmar.p2j.abi.values.PhpInt;
import top.kmar.p2j.abi.values.PhpNull;
import top.kmar.p2j.abi.values.PhpReference;
import top.kmar.p2j.abi.values.PhpValue;
import top.kmar.p2j.abi.values.string.PhpString;

import static org.junit.jupiter.api.Assertions.*;

class PhpFrameTest {

    @Test
    void tracksEachLocalOnceAcrossAssignmentsAndClears() {
        PhpString first = new PhpString();
        PhpString second = new PhpString();
        try (PhpFrame frame = new PhpFrame(2)) {
            frame.setLocal(0, new PhpInt(42));
            frame.setLocal(0, first);
            frame.setLocal(0, first);
            assertTrue(first.isExclusive());
            frame.setLocal(1, first);
            assertFalse(first.isExclusive());
            frame.setLocal(0, second);
            assertTrue(first.isExclusive());
            assertTrue(second.isExclusive());
            frame.setLocal(0, PhpNull.INSTANCE);
            assertFalse(second.isExclusive());
            frame.clearLocal(1);
            frame.clearLocal(1);
            assertFalse(first.isExclusive());
        }
    }

    @Test
    void localSlotsShareUntilWriteAndReleaseOnOverwriteOrUnset() {
        PhpString original = new PhpString(new byte[] {'1', '2'});
        try (PhpFrame frame = new PhpFrame(2)) {
            PhpValue a = frame.local(0);
            PhpValue b = frame.local(1);
            assertSame(PhpNull.INSTANCE, a.get());
            a.set(original);
            a.assign(a);
            a.set(original);
            assertTrue(original.isExclusive());
            b.assign(a);
            b.assign(a);
            assertSame(original, b.get());
            assertFalse(original.isExclusive());

            b.set(b.toPhpString().set(0, (byte) '9'));
            assertEquals(12, a.toLong());
            assertEquals(92, b.toLong());
            assertTrue(original.isExclusive());
            PhpString changed = b.toPhpString();
            assertTrue(changed.isExclusive());
            b.set(new PhpInt(42));
            assertFalse(changed.isExclusive());
            assertEquals(42, b.toLong());

            b.assign(a);
            b.unset();
            b.unset();
            assertTrue(original.isExclusive());
            assertSame(original, a.toPhpString().set(0, (byte) '8'));
        }
        assertFalse(original.isExclusive());
    }

    @Test
    void referenceWritesSurviveExceptionalCalleeExit() {
        PhpString original = new PhpString(new byte[] {'1'});
        PhpString replacement = new PhpString(new byte[] {'2'});
        try (PhpFrame caller = new PhpFrame(1)) {
            PhpValue argument = caller.local(0);
            argument.set(original);
            int mark = caller.mark();
            PhpReference reference = caller.hold(argument.reference());
            assertThrows(PhpException.class, () -> {
                try (PhpFrame callee = new PhpFrame(2)) {
                    PhpValue parameter = callee.local(0);
                    parameter.bind(reference);
                    PhpValue saved = callee.local(1);
                    saved.assign(parameter);
                    parameter.set(replacement);
                    assertSame(original, saved.get());
                    assertTrue(original.isExclusive());
                    assertTrue(replacement.isExclusive());
                    throw new PhpException("Call failed");
                }
            });
            caller.releaseTo(mark);
            assertFalse(original.isExclusive());
            assertSame(replacement, argument.get());
            assertTrue(replacement.isExclusive());
        }
        assertFalse(replacement.isExclusive());
    }

    @Test
    void independentSlotKeepsItsOwnHoldAfterFrameCloses() {
        PhpString initial = new PhpString(new byte[] {'1'});
        PhpValue global = new PhpValue(initial);
        try (PhpFrame frame = new PhpFrame(1)) {
            PhpValue local = frame.local(0);
            local.assign(global);
            assertFalse(initial.isExclusive());
            local.set(local.toPhpString().set(0, (byte) '2'));
            assertEquals(1, global.toLong());
            global.assign(local);
            assertFalse(initial.isExclusive());
            assertFalse(global.toPhpString().isExclusive());
        }
        assertEquals(2, global.toLong());
        assertTrue(global.toPhpString().isExclusive());
        global.unset();
    }

    @Test
    void closedFrameRejectsReadsAndWritesThroughExistingSlots() {
        PhpFrame frame = new PhpFrame(1);
        PhpValue local = frame.local(0);
        PhpString shared = new PhpString(new byte[] {'7'});
        PhpValue retained = new PhpValue(shared);
        local.assign(retained);
        frame.close();
        assertTrue(shared.isExclusive());
        assertThrows(IllegalStateException.class, () -> frame.local(0));
        assertThrows(IllegalStateException.class, local::get);
        assertThrows(IllegalStateException.class, local::toPhpString);
        assertThrows(IllegalStateException.class, local::toLong);
        assertThrows(IllegalStateException.class, () -> retained.compare(local));
        assertThrows(IllegalStateException.class, () -> retained.assign(local));
        assertThrows(IllegalStateException.class, () -> local.assign(local));
        assertThrows(IllegalStateException.class, () -> local.set(shared));
        assertThrows(IllegalStateException.class, local::unset);
        assertTrue(shared.isExclusive());
        retained.unset();
    }

    @Test
    void eachLocalNumberHasOnlyOneOwner() {
        try (PhpFrame frame = new PhpFrame(3)) {
            assertThrows(IndexOutOfBoundsException.class, () -> frame.local(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> frame.local(3));
            PhpValue last = frame.local(2);
            PhpValue first = frame.local(0);
            PhpString value = new PhpString();
            first.set(value);
            assertThrows(IllegalStateException.class, () -> frame.local(0));
            assertThrows(IllegalStateException.class, () -> frame.local(2));
            assertThrows(IllegalStateException.class, () -> frame.clearLocal(0));
            assertThrows(IllegalStateException.class, () -> frame.setLocal(2, value));
            assertTrue(value.isExclusive());
            assertSame(PhpNull.INSTANCE, last.get());
            frame.setLocal(1, value);
            assertThrows(IllegalStateException.class, () -> frame.local(1));
        }
    }

    @Test
    void boundLocalCannotLoseItsHoldThroughTheFrameApi() {
        assertThrows(NoSuchMethodException.class,
                () -> PhpFrame.class.getMethod("updateLocal", int.class, ISlotContent.class));
        try (PhpFrame frame = new PhpFrame(2)) {
            PhpValue a = frame.local(0);
            PhpValue b = frame.local(1);
            a.set(new PhpString(new byte[] {'1', '2'}));
            b.assign(a);
            assertThrows(IllegalStateException.class, () -> frame.setLocal(0, PhpNull.INSTANCE));
            assertThrows(IllegalStateException.class, () -> frame.clearLocal(0));
            a.set(a.toPhpString().set(0, (byte) '9'));
            assertEquals(92, a.toLong());
            assertEquals(12, b.toLong());
        }
    }

    @Test
    void keepsEarlierArgumentStableWhileLaterArgumentWritesToSource() {
        PhpString original = new PhpString(new byte[] {'1', '2'});
        try (PhpFrame frame = new PhpFrame(2)) {
            PhpValue source = frame.local(0);
            PhpValue result = frame.local(1);
            source.set(original);
            int mark = frame.mark();
            PhpString argument = frame.hold(source.toPhpString());
            PhpString changed = source.toPhpString().set(0, (byte) '9');
            source.set(changed);
            assertEquals(12, argument.toLong());
            assertEquals(92, changed.toLong());

            // 模拟函数原样返回第一个实参，先登记接收槽，再释放临时持有。
            result.set(argument);
            frame.releaseTo(mark);
            assertSame(original, result.get());
            assertTrue(original.isExclusive());
            assertTrue(changed.isExclusive());
        }
    }

    @Test
    void growsTemporaryStackAndReleasesOnlyTheRequestedRange() {
        PhpString outer = new PhpString();
        PhpString inner = new PhpString();
        try (PhpFrame frame = new PhpFrame(0)) {
            PhpInt number = new PhpInt(42);
            assertSame(number, frame.hold(number));
            assertEquals(0, frame.mark());
            frame.hold(outer);
            int mark = frame.mark();
            for (int i = 0; i < 64; i++) frame.hold(inner);
            assertEquals(mark + 64, frame.mark());
            frame.releaseTo(mark + 1);
            assertTrue(inner.isExclusive());
            frame.releaseTo(mark);
            assertFalse(inner.isExclusive());
            assertTrue(outer.isExclusive());
            frame.hold(outer);
            assertFalse(outer.isExclusive());
            frame.releaseTo(mark);
            assertTrue(outer.isExclusive());
        }
        assertFalse(outer.isExclusive());
    }

    @Test
    void catchAndFinallyKeepCompletedAssignmentsAndOuterTemporaries() {
        PhpString outer = new PhpString();
        PhpString local = new PhpString(new byte[] {'1'});
        try (PhpFrame frame = new PhpFrame(1)) {
            frame.hold(outer);
            int mark = frame.mark();
            try {
                frame.setLocal(0, local);
                frame.hold(local);
                throw new PhpException("Second argument failed");
            } catch (PhpException expected) {
                frame.releaseTo(mark);
                assertTrue(local.isExclusive());
                assertSame(local, local.set(0, (byte) '2'));
            } finally {
                frame.releaseTo(mark);
                assertEquals(2, local.toLong());
                assertTrue(outer.isExclusive());
            }
        }
    }

    @Test
    void exceptionalExitReleasesOnlyThisFramesHoldsAndCloseIsIdempotent() {
        PhpString shared = new PhpString();
        PhpValue caller = new PhpValue(shared);
        PhpFrame frame = new PhpFrame(2);
        assertThrows(PhpException.class, () -> {
            try (frame) {
                frame.setLocal(0, caller.get());
                frame.setLocal(1, shared);
                frame.hold(shared);
                throw new PhpException("Call failed");
            }
        });
        frame.close();
        assertTrue(shared.isExclusive());
        assertThrows(IllegalStateException.class, () -> frame.hold(shared));
        assertThrows(IllegalStateException.class, () -> frame.setLocal(0, shared));
        caller.unset();
        assertFalse(shared.isExclusive());
    }

    @Test
    void rejectsInvalidSlotsAndMarksBeforeChangingOwnership() {
        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new PhpFrame(-1));
        PhpString value = new PhpString();
        try (PhpFrame frame = new PhpFrame(1)) {
            assertThrows(IndexOutOfBoundsException.class, () -> frame.clearLocal(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> frame.setLocal(1, value));
            frame.hold(value);
            assertThrows(IllegalArgumentException.class, () -> frame.releaseTo(-1));
            assertThrows(IllegalArgumentException.class, () -> frame.releaseTo(2));
            assertEquals(1, frame.mark());
            assertTrue(value.isExclusive());
        }
    }
}
