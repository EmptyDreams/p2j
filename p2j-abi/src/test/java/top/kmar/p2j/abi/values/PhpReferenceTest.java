package top.kmar.p2j.abi.values;

import org.junit.jupiter.api.Test;
import top.kmar.p2j.abi.PhpFrame;
import top.kmar.p2j.abi.values.string.PhpString;

import static org.junit.jupiter.api.Assertions.*;

class PhpReferenceTest {

    @Test
    void aliasesHoldOneStringAndSeparateTogetherFromAnOrdinaryCopy() {
        PhpString original = new PhpString(new byte[] {'1', '2'});
        try (PhpFrame frame = new PhpFrame(3)) {
            PhpValue a = frame.local(0);
            PhpValue b = frame.local(1);
            PhpValue copy = frame.local(2);
            a.set(original);
            b.bind(a);
            b.bind(a);
            a.bind(a);
            assertSame(a.reference(), b.reference());
            assertTrue(original.isExclusive());

            copy.assign(b);
            assertFalse(original.isExclusive());
            b.set(b.toPhpString().set(0, (byte) '9'));
            assertEquals(92, a.toLong());
            assertSame(a.get(), b.get());
            assertEquals(12, copy.toLong());
            assertTrue(original.isExclusive());
            assertTrue(b.toPhpString().isExclusive());

            a.unset();
            a.set(new PhpInt(42));
            assertEquals(42, a.toLong());
            assertEquals(92, b.toLong());
        }
        assertFalse(original.isExclusive());
    }

    @Test
    void assigningNullWritesThroughWhileUnsetOnlyRemovesTheBinding() {
        PhpValue a = new PhpValue(new PhpInt(1));
        PhpValue b = new PhpValue();
        b.bind(a);
        b.set(PhpNull.INSTANCE);
        assertSame(PhpNull.INSTANCE, a.get());
        b.assign(new PhpValue(new PhpInt(2)));
        assertEquals(2, a.toLong());
        b.unset();
        b.set(new PhpInt(3));
        assertEquals(2, a.toLong());
        assertEquals(3, b.toLong());
        a.unset();
    }

    @Test
    void parameterCanUnbindAndRebindWithoutRedirectingCaller() {
        PhpValue first = new PhpValue(new PhpInt(1));
        PhpValue second = new PhpValue(new PhpInt(2));
        try (PhpFrame callee = new PhpFrame(2)) {
            PhpValue x = callee.local(0);
            PhpValue y = callee.local(1);
            x.bind(first.reference());
            y.bind(second.reference());
            x.set(new PhpInt(123));
            x.unset();
            x.set(new PhpInt(456));
            assertEquals(123, first.toLong());
            x.bind(y);
            x.set(new PhpInt(789));
            assertEquals(789, y.toLong());
        }
        assertEquals(123, first.toLong());
        assertEquals(789, second.toLong());
        first.unset();
        second.unset();
    }

    @Test
    void earlierReferenceArgumentSurvivesRebindingDuringLaterArgumentEvaluation() {
        PhpString original = new PhpString(new byte[] {'1'});
        try (PhpFrame caller = new PhpFrame(2)) {
            PhpValue a = caller.local(0);
            PhpValue other = caller.local(1);
            a.set(original);
            other.set(new PhpInt(2));
            int mark = caller.mark();
            PhpReference argument = caller.hold(a.reference());
            a.bind(other);
            assertTrue(original.isExclusive());
            try (PhpFrame callee = new PhpFrame(1)) {
                PhpValue x = callee.local(0);
                x.bind(argument);
                assertSame(original, x.get());
                x.set(new PhpInt(3));
                assertFalse(original.isExclusive());
                assertEquals(2, a.toLong());
            }
            caller.releaseTo(mark);
            assertThrows(IllegalStateException.class, argument::release);
        }
    }

    @Test
    void bindingOutlivesItsOriginalFrameAndReleasesDataOnLastUnset() {
        PhpValue retained = new PhpValue();
        PhpString original = new PhpString(new byte[] {'1'});
        PhpString replacement = new PhpString(new byte[] {'2'});
        try (PhpFrame frame = new PhpFrame(1)) {
            PhpValue local = frame.local(0);
            local.set(original);
            retained.bind(local);
        }
        assertSame(original, retained.get());
        assertTrue(original.isExclusive());
        retained.set(replacement);
        assertFalse(original.isExclusive());
        assertTrue(replacement.isExclusive());
        retained.unset();
        assertFalse(replacement.isExclusive());
    }

    @Test
    void releasedReferenceCannotReachDataStillOwnedByAnotherSlot() {
        PhpString original = new PhpString(new byte[] {'1', '2'});
        PhpValue source = new PhpValue(original);
        PhpReference reference = source.reference();
        PhpValue copy = new PhpValue();
        copy.assign(source);
        source.unset();
        assertSame(original, copy.toPhpString().set(0, (byte) '9'));
        assertEquals(92, copy.toLong());

        assertThrows(IllegalStateException.class, reference::read);
        assertThrows(IllegalStateException.class, () -> reference.write(new PhpInt(3)));
        assertThrows(IllegalStateException.class, reference::asReference);
        assertThrows(IllegalStateException.class, reference::share);
        assertThrows(IllegalStateException.class, reference::release);
        assertThrows(IllegalStateException.class, () -> copy.bind(reference));
        assertSame(original, copy.get());
        assertTrue(original.isExclusive());
        copy.unset();
    }

    @Test
    void failedReferenceAcquisitionPreservesTheFrameLedger() {
        PhpReference reference = PhpNull.INSTANCE.asReference();
        assertSame(PhpNull.INSTANCE, reference.read());
        try (PhpFrame frame = new PhpFrame(1)) {
            int mark = frame.mark();
            frame.hold(reference);
            frame.releaseTo(mark);
            PhpValue local = frame.local(0);
            PhpString original = new PhpString();
            local.set(original);
            assertThrows(IllegalStateException.class, () -> frame.hold(reference));
            assertEquals(mark, frame.mark());
            assertThrows(IllegalStateException.class, () -> local.bind(reference));
            assertSame(original, local.get());
            assertTrue(original.isExclusive());
        }
    }

    @Test
    void closedSlotCannotChangeAReferenceThatStillHasOtherOwners() {
        PhpValue live = new PhpValue(new PhpInt(1));
        PhpValue closed;
        try (PhpFrame frame = new PhpFrame(1)) {
            closed = frame.local(0);
            closed.bind(live);
        }
        assertThrows(IllegalStateException.class, () -> closed.set(new PhpInt(2)));
        assertThrows(IllegalStateException.class, closed::reference);
        assertThrows(IllegalStateException.class, () -> live.bind(closed));
        assertThrows(IllegalStateException.class, closed::unset);
        assertThrows(NullPointerException.class, () -> live.set(null));
        assertEquals(1, live.toLong());
        live.unset();
    }
}
