package de.adito.propertly.core.api;

import de.adito.propertly.core.spi.*;
import org.jetbrains.annotations.*;

import java.util.*;

/**
 * Common implementation base for the children containers used by {@link AbstractNode}.
 * <p>
 * Both mutable and static property pits use the array-backed {@link NodeChildren}.
 */
abstract class AbstractNodeChildren implements Iterable<INode>
{
  int modCount;

  public abstract void clear();

  public void add(@NotNull INode pNode)
  {
    add(null, pNode);
  }

  public abstract void add(@Nullable Integer pIndex, @NotNull INode pNode);

  /**
   * Adds a child whose name is already known to be absent from this container.
   */
  public void addNew(@Nullable Integer pIndex, @NotNull INode pNode)
  {
    add(pIndex, pNode);
  }

  public abstract boolean remove(@NotNull INode pNode);

  public abstract void remove(int pIndex);

  public abstract void rename(@NotNull IPropertyDescription pPropertyDescription, @NotNull String pName);

  public abstract int indexOf(@NotNull IPropertyDescription pPropertyDescription);

  public abstract void reorder(@NotNull Comparator pComparator);

  abstract int size();

  @NotNull
  public List<INode> asList()
  {
    return new ReadOnlyChildrenListView();
  }

  @Nullable
  public abstract INode find(@NotNull String pName);

  @Nullable
  public abstract INode find(@NotNull IPropertyDescription<?, ?> pPropertyDescription);

  @NotNull
  public abstract INode get(int pIndex);

  @NotNull
  @Override
  public Iterator<INode> iterator()
  {
    return asList().iterator();
  }

  /**
   * Live, unmodifiable and random-access list view matching the semantics of the
   * previous {@code Collections.unmodifiableList(ArrayList)} implementation.
   */
  private final class ReadOnlyChildrenListView extends AbstractList<INode> implements RandomAccess
  {
    @Override
    public INode get(int pIndex)
    {
      return AbstractNodeChildren.this.get(pIndex);
    }

    @Override
    public int size()
    {
      return AbstractNodeChildren.this.size();
    }

    @Override
    public Iterator<INode> iterator()
    {
      return new FailingIterator();
    }

    @Override
    public ListIterator<INode> listIterator()
    {
      return listIterator(0);
    }

    @Override
    public ListIterator<INode> listIterator(int pIndex)
    {
      return new FailingListIterator(pIndex);
    }

    @Override
    public List<INode> subList(int pFromIndex, int pToIndex)
    {
      return new ReadOnlyChildrenSubListView(pFromIndex, pToIndex);
    }
  }

  private static void checkSubListRange(int pFromIndex, int pToIndex, int pSize)
  {
    if (pFromIndex < 0)
      throw new IndexOutOfBoundsException("fromIndex = " + pFromIndex);
    if (pToIndex > pSize)
      throw new IndexOutOfBoundsException("toIndex = " + pToIndex);
    if (pFromIndex > pToIndex)
      throw new IllegalArgumentException("fromIndex(" + pFromIndex + ") > toIndex(" + pToIndex + ")");
  }

  private final class ReadOnlyChildrenSubListView extends AbstractList<INode> implements RandomAccess
  {
    private final int from;
    private final int to;
    private final int expectedModCount;

    private ReadOnlyChildrenSubListView(int pFromIndex, int pToIndex)
    {
      checkSubListRange(pFromIndex, pToIndex, AbstractNodeChildren.this.size());
      from = pFromIndex;
      to = pToIndex;
      expectedModCount = AbstractNodeChildren.this.modCount;
    }

    private void checkSubListForComodification()
    {
      AbstractNodeChildren.this.checkForComodification(expectedModCount);
    }

    @Override
    public INode get(int pIndex)
    {
      checkSubListForComodification();
      if (pIndex < 0 || pIndex >= to - from)
        throw new IndexOutOfBoundsException("Index: " + pIndex);
      return AbstractNodeChildren.this.get(from + pIndex);
    }

    @Override
    public int size()
    {
      checkSubListForComodification();
      return to - from;
    }

    @Override
    public List<INode> subList(int pFromIndex, int pToIndex)
    {
      checkSubListForComodification();
      checkSubListRange(pFromIndex, pToIndex, to - from);
      return new ReadOnlyChildrenSubListView(from + pFromIndex, from + pToIndex);
    }

    @Override
    public Iterator<INode> iterator()
    {
      return listIterator();
    }

    @Override
    public ListIterator<INode> listIterator()
    {
      return listIterator(0);
    }

    @Override
    public ListIterator<INode> listIterator(int pIndex)
    {
      checkSubListForComodification();
      if (pIndex < 0 || pIndex > to - from)
        throw new IndexOutOfBoundsException("Index: " + pIndex);
      return new SubListIterator(from, to, from + pIndex, expectedModCount);
    }
  }

  private final class SubListIterator implements ListIterator<INode>
  {
    private final int from;
    private final int to;
    private final int expectedModCount;
    private int cursor;

    private SubListIterator(int pFrom, int pTo, int pCursor, int pExpectedModCount)
    {
      from = pFrom;
      to = pTo;
      cursor = pCursor;
      expectedModCount = pExpectedModCount;
    }

    @Override
    public boolean hasNext()
    {
      return cursor != to;
    }

    @Override
    public INode next()
    {
      checkForComodification(expectedModCount);
      int index = cursor;
      if (index >= to)
        throw new NoSuchElementException();
      INode node = AbstractNodeChildren.this.get(index);
      cursor = index + 1;
      return node;
    }

    @Override
    public boolean hasPrevious()
    {
      return cursor != from;
    }

    @Override
    public INode previous()
    {
      checkForComodification(expectedModCount);
      int index = cursor - 1;
      if (index < from)
        throw new NoSuchElementException();
      INode node = AbstractNodeChildren.this.get(index);
      cursor = index;
      return node;
    }

    @Override
    public int nextIndex()
    {
      return cursor - from;
    }

    @Override
    public int previousIndex()
    {
      return cursor - from - 1;
    }

    @Override
    public void remove()
    {
      throw new UnsupportedOperationException();
    }

    @Override
    public void set(INode pNode)
    {
      throw new UnsupportedOperationException();
    }

    @Override
    public void add(INode pNode)
    {
      throw new UnsupportedOperationException();
    }
  }

  private void checkForComodification(int pExpectedModCount)
  {
    if (modCount != pExpectedModCount)
      throw new ConcurrentModificationException();
  }

  private final class FailingIterator implements Iterator<INode>
  {
    private int cursor;
    private int expectedModCount = modCount;

    @Override
    public boolean hasNext()
    {
      return cursor != AbstractNodeChildren.this.size();
    }

    @Override
    public INode next()
    {
      checkForComodification(expectedModCount);
      int index = cursor;
      if (index >= AbstractNodeChildren.this.size())
        throw new NoSuchElementException();
      INode node = AbstractNodeChildren.this.get(index);
      cursor = index + 1;
      return node;
    }

    @Override
    public void remove()
    {
      throw new UnsupportedOperationException();
    }
  }

  private final class FailingListIterator implements ListIterator<INode>
  {
    private int cursor;
    private int expectedModCount = modCount;

    private FailingListIterator(int pIndex)
    {
      if (pIndex < 0 || pIndex > AbstractNodeChildren.this.size())
        throw new IndexOutOfBoundsException("Index: " + pIndex);
      cursor = pIndex;
    }

    @Override
    public boolean hasNext()
    {
      return cursor != AbstractNodeChildren.this.size();
    }

    @Override
    public INode next()
    {
      checkForComodification(expectedModCount);
      int index = cursor;
      if (index >= AbstractNodeChildren.this.size())
        throw new NoSuchElementException();
      INode node = AbstractNodeChildren.this.get(index);
      cursor = index + 1;
      return node;
    }

    @Override
    public boolean hasPrevious()
    {
      return cursor != 0;
    }

    @Override
    public INode previous()
    {
      checkForComodification(expectedModCount);
      int index = cursor - 1;
      if (index < 0)
        throw new NoSuchElementException();
      INode node = AbstractNodeChildren.this.get(index);
      cursor = index;
      return node;
    }

    @Override
    public int nextIndex()
    {
      return cursor;
    }

    @Override
    public int previousIndex()
    {
      return cursor - 1;
    }

    @Override
    public void remove()
    {
      throw new UnsupportedOperationException();
    }

    @Override
    public void set(INode pNode)
    {
      throw new UnsupportedOperationException();
    }

    @Override
    public void add(INode pNode)
    {
      throw new UnsupportedOperationException();
    }
  }
}
