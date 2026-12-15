package io.github.haswellcore.util;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * An insertion-ordered list that rejects elements already present according to {@link Object#equals(Object)}.
 * The backing set and list are updated together so every supported mutation path, including iterators and
 * sublists, preserves the uniqueness invariant.
 */
public class HashedArrayList<E> extends ArrayList<E> {

    private final Set<E> hashed = new HashSet<E>();

    public HashedArrayList() {
        super();
    }

    public HashedArrayList(int initialCapacity) {
        super(initialCapacity);
    }

    public HashedArrayList(Collection<? extends E> values) {
        super();
        addAll(values);
    }

    @Override
    public synchronized boolean add(E element) {
        if (!hashed.add(element)) {
            return false;
        }
        try {
            super.add(element);
        } catch (RuntimeException | Error failure) {
            hashed.remove(element);
            throw failure;
        }
        return true;
    }

    @Override
    public synchronized void add(int index, E element) {
        checkPositionIndex(index);
        if (!hashed.add(element)) {
            return;
        }
        try {
            super.add(index, element);
        } catch (RuntimeException | Error failure) {
            hashed.remove(element);
            throw failure;
        }
    }

    @Override
    public synchronized boolean addAll(Collection<? extends E> values) {
        Objects.requireNonNull(values, "values");
        return addAll(size(), values);
    }

    @Override
    public synchronized boolean addAll(int index, Collection<? extends E> values) {
        checkPositionIndex(index);
        Objects.requireNonNull(values, "values");

        // Snapshot first so addAll(this) and addAll(subList(...)) do not invalidate their own iterator.
        Collection<? extends E> snapshot = new ArrayList<E>(values);
        boolean changed = false;
        int insertAt = index;
        for (E element : snapshot) {
            if (hashed.add(element)) {
                try {
                    super.add(insertAt++, element);
                } catch (RuntimeException | Error failure) {
                    hashed.remove(element);
                    throw failure;
                }
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public synchronized void clear() {
        super.clear();
        hashed.clear();
    }

    @Override
    public synchronized boolean contains(Object value) {
        return hashed.contains(value);
    }

    @Override
    public synchronized boolean containsAll(Collection<?> values) {
        Objects.requireNonNull(values, "values");
        for (Object value : values) {
            if (!hashed.contains(value)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public synchronized E get(int index) {
        return super.get(index);
    }

    @Override
    public synchronized int indexOf(Object value) {
        return super.indexOf(value);
    }

    @Override
    public synchronized boolean isEmpty() {
        return super.isEmpty();
    }

    @Override
    public synchronized Iterator<E> iterator() {
        return new HashedIterator(super.iterator());
    }

    @Override
    public synchronized int lastIndexOf(Object value) {
        return super.lastIndexOf(value);
    }

    @Override
    public synchronized ListIterator<E> listIterator() {
        return listIterator(0);
    }

    @Override
    public synchronized ListIterator<E> listIterator(int index) {
        return new HashedListIterator(super.listIterator(index));
    }

    @Override
    public synchronized boolean remove(Object value) {
        int index = super.indexOf(value);
        if (index < 0) {
            return false;
        }
        remove(index);
        return true;
    }

    @Override
    public synchronized E remove(int index) {
        E removed = super.remove(index);
        hashed.remove(removed);
        return removed;
    }

    @Override
    public synchronized boolean removeAll(Collection<?> values) {
        Objects.requireNonNull(values, "values");
        Set<?> membership = new HashSet<Object>(values);
        boolean changed = false;
        Iterator<E> iterator = iterator();
        while (iterator.hasNext()) {
            if (membership.contains(iterator.next())) {
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public synchronized boolean retainAll(Collection<?> values) {
        Objects.requireNonNull(values, "values");
        Set<?> membership = new HashSet<Object>(values);
        boolean changed = false;
        Iterator<E> iterator = iterator();
        while (iterator.hasNext()) {
            if (!membership.contains(iterator.next())) {
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public synchronized E set(int index, E element) {
        E previous = super.get(index);
        if (Objects.equals(previous, element)) {
            if (previous != element) {
                super.set(index, element);
                hashed.remove(previous);
                hashed.add(element);
            }
            return previous;
        }
        if (hashed.contains(element)) {
            // A set-backed list cannot replace an item with another item already present.
            return previous;
        }
        super.set(index, element);
        hashed.remove(previous);
        hashed.add(element);
        return previous;
    }

    @Override
    public synchronized int size() {
        return super.size();
    }

    @Override
    public synchronized List<E> subList(int fromIndex, int toIndex) {
        checkRange(fromIndex, toIndex);
        return new HashedSubList(null, fromIndex, toIndex - fromIndex);
    }

    @Override
    public synchronized Object[] toArray() {
        return super.toArray();
    }

    @Override
    public synchronized <T> T[] toArray(T[] array) {
        return super.toArray(array);
    }

    @Override
    protected synchronized void removeRange(int fromIndex, int toIndex) {
        checkRange(fromIndex, toIndex);
        if (fromIndex == toIndex) {
            return;
        }
        for (int index = fromIndex; index < toIndex; index++) {
            hashed.remove(super.get(index));
        }
        super.removeRange(fromIndex, toIndex);
    }

    @Override
    public synchronized boolean removeIf(Predicate<? super E> filter) {
        Objects.requireNonNull(filter, "filter");
        boolean changed = false;
        Iterator<E> iterator = iterator();
        while (iterator.hasNext()) {
            if (filter.test(iterator.next())) {
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public synchronized void replaceAll(UnaryOperator<E> operator) {
        Objects.requireNonNull(operator, "operator");
        ListIterator<E> iterator = listIterator();
        while (iterator.hasNext()) {
            iterator.set(operator.apply(iterator.next()));
        }
    }

    @Override
    public synchronized void sort(java.util.Comparator<? super E> comparator) {
        // Sorting changes only order; membership in the backing set is unchanged.
        super.sort(comparator);
    }

    @Override
    public synchronized Object clone() {
        return new HashedArrayList<E>(this);
    }

    private void checkPositionIndex(int index) {
        if (index < 0 || index > super.size()) {
            throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + super.size());
        }
    }

    private void checkRange(int fromIndex, int toIndex) {
        if (fromIndex < 0 || toIndex > super.size() || fromIndex > toIndex) {
            throw new IndexOutOfBoundsException("Range: " + fromIndex + ".." + toIndex + ", Size: " + super.size());
        }
    }

    private final class HashedIterator implements Iterator<E> {
        private final Iterator<E> delegate;
        private E last;
        private boolean canRemove;

        private HashedIterator(Iterator<E> delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean hasNext() {
            synchronized (HashedArrayList.this) {
                return delegate.hasNext();
            }
        }

        @Override
        public E next() {
            synchronized (HashedArrayList.this) {
                last = delegate.next();
                canRemove = true;
                return last;
            }
        }

        @Override
        public void remove() {
            synchronized (HashedArrayList.this) {
                if (!canRemove) {
                    throw new IllegalStateException();
                }
                delegate.remove();
                hashed.remove(last);
                last = null;
                canRemove = false;
            }
        }
    }

    private final class HashedListIterator implements ListIterator<E> {
        private final ListIterator<E> delegate;
        private E last;
        private boolean canModify;

        private HashedListIterator(ListIterator<E> delegate) {
            this.delegate = delegate;
        }

        @Override
        public void add(E element) {
            synchronized (HashedArrayList.this) {
                canModify = false;
                // ArrayList.ListItr.add dispatches to HashedArrayList.add(int, E), which owns
                // the set/list update. Pre-adding here makes that override see a duplicate and
                // silently skip the actual insertion.
                if (hashed.contains(element)) {
                    return;
                }
                delegate.add(element);
            }
        }

        @Override
        public boolean hasNext() {
            synchronized (HashedArrayList.this) {
                return delegate.hasNext();
            }
        }

        @Override
        public boolean hasPrevious() {
            synchronized (HashedArrayList.this) {
                return delegate.hasPrevious();
            }
        }

        @Override
        public E next() {
            synchronized (HashedArrayList.this) {
                last = delegate.next();
                canModify = true;
                return last;
            }
        }

        @Override
        public int nextIndex() {
            synchronized (HashedArrayList.this) {
                return delegate.nextIndex();
            }
        }

        @Override
        public E previous() {
            synchronized (HashedArrayList.this) {
                last = delegate.previous();
                canModify = true;
                return last;
            }
        }

        @Override
        public int previousIndex() {
            synchronized (HashedArrayList.this) {
                return delegate.previousIndex();
            }
        }

        @Override
        public void remove() {
            synchronized (HashedArrayList.this) {
                if (!canModify) {
                    throw new IllegalStateException();
                }
                delegate.remove();
                hashed.remove(last);
                last = null;
                canModify = false;
            }
        }

        @Override
        public void set(E element) {
            synchronized (HashedArrayList.this) {
                if (!canModify) {
                    throw new IllegalStateException();
                }
                if (!Objects.equals(last, element) && hashed.contains(element)) {
                    // The list rejects a replacement with another present element. Do not
                    // update the membership index when that replacement is rejected.
                    return;
                }
                // ArrayList.ListItr.set dispatches to HashedArrayList.set(int, E), which
                // performs the list and membership-index update as one operation.
                delegate.set(element);
                last = element;
            }
        }
    }

    private final class HashedSubList extends AbstractList<E> implements RandomAccess {
        private final HashedSubList parent;
        private final int offset;
        private int length;
        private int expectedModCount;

        private HashedSubList(HashedSubList parent, int offset, int length) {
            this.parent = parent;
            this.offset = offset;
            this.length = length;
            this.expectedModCount = HashedArrayList.this.modCount;
            this.modCount = HashedArrayList.this.modCount;
        }

        @Override
        public E get(int index) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkElementIndex(index);
                return HashedArrayList.this.get(offset + index);
            }
        }

        @Override
        public int size() {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                return length;
            }
        }

        @Override
        public ListIterator<E> listIterator() {
            return listIterator(0);
        }

        @Override
        public ListIterator<E> listIterator(int index) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkPositionIndex(index);
                return new HashedSubListIterator(this, index);
            }
        }

        @Override
        public E set(int index, E element) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkElementIndex(index);
                return HashedArrayList.this.set(offset + index, element);
            }
        }

        @Override
        public void add(int index, E element) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkPositionIndex(index);
                int oldSize = HashedArrayList.this.size();
                HashedArrayList.this.add(offset + index, element);
                if (HashedArrayList.this.size() != oldSize) {
                    updateAfterStructuralChange(1);
                }
            }
        }

        @Override
        public boolean addAll(int index, Collection<? extends E> values) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkPositionIndex(index);
                int oldSize = HashedArrayList.this.size();
                boolean changed = HashedArrayList.this.addAll(offset + index, values);
                if (changed) {
                    updateAfterStructuralChange(HashedArrayList.this.size() - oldSize);
                }
                return changed;
            }
        }

        @Override
        public E remove(int index) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkElementIndex(index);
                E removed = HashedArrayList.this.remove(offset + index);
                updateAfterStructuralChange(-1);
                return removed;
            }
        }

        @Override
        protected void removeRange(int fromIndex, int toIndex) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkRange(fromIndex, toIndex);
                if (fromIndex == toIndex) {
                    return;
                }
                HashedArrayList.this.removeRange(offset + fromIndex, offset + toIndex);
                updateAfterStructuralChange(fromIndex - toIndex);
            }
        }

        @Override
        public List<E> subList(int fromIndex, int toIndex) {
            synchronized (HashedArrayList.this) {
                checkForComodification();
                checkRange(fromIndex, toIndex);
                return new HashedSubList(this, offset + fromIndex, toIndex - fromIndex);
            }
        }

        /**
         * Propagates a structural change from this view through every enclosing view.
         * A child subList is still a view of its parent's range, so a mutation through the child
         * must update the length and fail-fast counters of all ancestors as well as itself.
         */
        private void updateAfterStructuralChange(int sizeDelta) {
            for (HashedSubList view = this; view != null; view = view.parent) {
                view.length += sizeDelta;
                view.expectedModCount = HashedArrayList.this.modCount;
                view.modCount = HashedArrayList.this.modCount;
            }
        }

        private void checkForComodification() {
            if (expectedModCount != HashedArrayList.this.modCount) {
                throw new ConcurrentModificationException();
            }
        }

        private void checkElementIndex(int index) {
            if (index < 0 || index >= length) {
                throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + length);
            }
        }

        private void checkPositionIndex(int index) {
            if (index < 0 || index > length) {
                throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + length);
            }
        }

        private void checkRange(int fromIndex, int toIndex) {
            if (fromIndex < 0 || toIndex > length || fromIndex > toIndex) {
                throw new IndexOutOfBoundsException("Range: " + fromIndex + ".." + toIndex + ", Size: " + length);
            }
        }
    }

    private final class HashedSubListIterator implements ListIterator<E> {
        private final HashedSubList list;
        private final ListIterator<E> delegate;
        private int cursor;
        private int lastIndex = -1;
        private E last;
        private boolean canModify;

        private HashedSubListIterator(HashedSubList list, int index) {
            this.list = list;
            this.cursor = index;
            this.delegate = HashedArrayList.this.listIterator(list.offset + index);
        }

        @Override
        public void add(E element) {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                int oldSize = HashedArrayList.this.size();
                delegate.add(element);
                int added = HashedArrayList.this.size() - oldSize;
                if (added > 0) {
                    cursor += added;
                    list.updateAfterStructuralChange(added);
                }
                last = null;
                lastIndex = -1;
                canModify = false;
            }
        }

        @Override
        public boolean hasNext() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                return cursor < list.length;
            }
        }

        @Override
        public boolean hasPrevious() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                return cursor > 0;
            }
        }

        @Override
        public E next() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                if (cursor >= list.length) {
                    throw new java.util.NoSuchElementException();
                }
                last = delegate.next();
                lastIndex = cursor++;
                canModify = true;
                return last;
            }
        }

        @Override
        public int nextIndex() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                return cursor;
            }
        }

        @Override
        public E previous() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                if (cursor <= 0) {
                    throw new java.util.NoSuchElementException();
                }
                last = delegate.previous();
                lastIndex = --cursor;
                canModify = true;
                return last;
            }
        }

        @Override
        public int previousIndex() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                return cursor - 1;
            }
        }

        @Override
        public void remove() {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                if (!canModify) {
                    throw new IllegalStateException();
                }
                delegate.remove();
                if (lastIndex < cursor) {
                    cursor--;
                }
                list.updateAfterStructuralChange(-1);
                last = null;
                lastIndex = -1;
                canModify = false;
            }
        }

        @Override
        public void set(E element) {
            synchronized (HashedArrayList.this) {
                list.checkForComodification();
                if (!canModify) {
                    throw new IllegalStateException();
                }
                delegate.set(element);
                last = HashedArrayList.this.get(list.offset + lastIndex);
            }
        }
    }
}
