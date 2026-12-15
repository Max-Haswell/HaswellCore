package io.github.haswellcore.util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.ListIterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;

/**
 * An {@link ArrayList} whose iterators walk a copy of the list taken when they are created, so iterating never throws
 * {@link java.util.ConcurrentModificationException}, not even while another thread adds or removes elements. It is still
 * an {@code ArrayList}, so code that casts the list keeps working.
 * <p>
 * Writes must stay on one thread. A reader on another thread gets a best-effort copy; a simultaneous write may be
 * partially visible, but iteration does not fail fast. {@code Iterator.remove} removes the element from the live list;
 * {@code ListIterator.set} and {@code ListIterator.add} are not supported.
 */
public class SnapshotIteratingArrayList<E> extends ArrayList<E> {
    private static final Object REMOVED = new Object();

    @Override
    public Iterator<E> iterator() {
        return new SnapshotIterator(0);
    }

    @Override
    public ListIterator<E> listIterator() {
        return new SnapshotIterator(0);
    }

    @Override
    public ListIterator<E> listIterator(int index) {
        return new SnapshotIterator(index);
    }

    @Override
    public void forEach(Consumer<? super E> action) {
        Objects.requireNonNull(action);
        for (E e : this) {
            action.accept(e);
        }
    }

    @Override
    public Spliterator<E> spliterator() {
        return Spliterators.spliterator(snapshot(), Spliterator.ORDERED);
    }

    // ArrayList permits null elements. Do not compact nulls away: a null may be real list data.
    // As with any unsynchronized ArrayList read, a concurrent write may still make the copy reflect
    // a transient state; the snapshot iterator's guarantee is that it will not fail fast.
    private Object[] snapshot() {
        return toArray();
    }

    /** Removes the exact snapshot element where possible, rather than the first equal value. */
    private void removeSnapshotElement(int snapshotIndex, Object element) {
        if (snapshotIndex < size() && get(snapshotIndex) == element) {
            super.remove(snapshotIndex);
            return;
        }
        for (int i = 0; i < size(); i++) {
            if (get(i) == element) {
                super.remove(i);
                return;
            }
        }
    }

    private class SnapshotIterator implements ListIterator<E> {
        private final Object[] elements = snapshot();
        private int cursor;
        private int lastReturned = -1;

        SnapshotIterator(int index) {
            if (index < 0 || index > elements.length) throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + elements.length);
            cursor = index;
        }

        @Override
        public boolean hasNext() {
            skipRemovedForward();
            return cursor < elements.length;
        }

        @Override
        @SuppressWarnings("unchecked")
        public E next() {
            skipRemovedForward();
            if (cursor >= elements.length) throw new NoSuchElementException();
            lastReturned = cursor;
            return (E) elements[cursor++];
        }

        @Override
        public boolean hasPrevious() {
            skipRemovedBackward();
            return cursor > 0;
        }

        @Override
        @SuppressWarnings("unchecked")
        public E previous() {
            skipRemovedBackward();
            if (cursor <= 0) throw new NoSuchElementException();
            lastReturned = --cursor;
            return (E) elements[cursor];
        }

        @Override
        public int nextIndex() {
            int liveIndex = 0;
            for (int i = 0; i < cursor; i++) {
                if (elements[i] != REMOVED) {
                    liveIndex++;
                }
            }
            return liveIndex;
        }

        @Override
        public int previousIndex() {
            return nextIndex() - 1;
        }

        @Override
        public void remove() {
            if (lastReturned < 0) throw new IllegalStateException("next() or previous() has to be called before remove()");
            SnapshotIteratingArrayList.this.removeSnapshotElement(lastReturned, elements[lastReturned]);
            // Keep the immutable snapshot's cursor contract coherent in both directions: after
            // removing an element returned by previous(), next() must not return it again.
            elements[lastReturned] = REMOVED;
            lastReturned = -1;
        }

        private void skipRemovedForward() {
            while (cursor < elements.length && elements[cursor] == REMOVED) {
                cursor++;
            }
        }

        private void skipRemovedBackward() {
            while (cursor > 0 && elements[cursor - 1] == REMOVED) {
                cursor--;
            }
        }

        @Override
        public void set(E e) {
            throw new UnsupportedOperationException("This iterator walks a copy of the list, so it cannot replace elements in place - call set(index, element) on the list instead.");
        }

        @Override
        public void add(E e) {
            throw new UnsupportedOperationException("This iterator walks a copy of the list, so it cannot insert in place - call add(index, element) on the list instead.");
        }
    }
}
