package de.adito.propertly.core.api;

import de.adito.propertly.core.common.PPPIntrospector;
import de.adito.propertly.core.spi.*;
import org.jetbrains.annotations.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Children storage used by {@link Node} and {@link DelegatingNode}.
 * <p>
 * Mutable property pit providers store children in a single array. Name lookups are
 * served by a linear scan for small child counts (the common case) and by a lazily
 * created compact open-addressing table once repeated lookups or larger child counts
 * make it worthwhile.
 * <p>
 * Static property pit providers always have the same, fixed set of properties. They
 * use the same container object (so captured list views survive arbitrary value
 * replacements exactly like the previous implementation), but store their nodes in
 * canonical layout order and share the name-to-index mapping per provider class
 * through {@link StaticPitLayout}.
 *
 * @author j.boesl, 09.11.14
 */
class NodeChildren extends AbstractNodeChildren
{
  private static final INode[] EMPTY_NODES = new INode[0];
  private static final Object[] PENDING_LOOKUP = new Object[0];
  private static final int LINEAR_LOOKUP_THRESHOLD = 4;
  private static final int IMMEDIATE_INDEX_THRESHOLD = 8;

  private INode[] children = EMPTY_NODES;
  private int size;
  /**
   * In dynamic mode: {@code null}, {@link #PENDING_LOOKUP} or the compact name index
   * array. In static mode: the {@link StaticState} describing layout and display order.
   */
  @Nullable
  private Object auxiliary;

  /**
   * Removes all elements from the underlying data structures, effectively clearing
   * the collection of child nodes.
   */
  @Override
  public void clear()
  {
    if (isStatic())
      Arrays.fill(children, 0, children.length, null);
    else
      Arrays.fill(children, 0, size, null);
    size = 0;
    auxiliary = null;
    modCount++;
  }

  /**
   * Adds a child node to the current node structure at the specified index.
   * If the index is null, the new node is appended at the end of the children list.
   *
   * @param pNode the child node to be added
   */
  @Override
  public void add(@NotNull INode pNode)
  {
    add(null, pNode);
  }

  /**
   * Adds a child node to the current node structure at the specified index or appends it at
   * the end if the index is null.
   *
   * @param pIndex the numerical index where the child node should be inserted, or null to add
   *               the node at the end of the children list
   * @param pNode  the child node to be added
   */
  @Override
  public void add(@Nullable Integer pIndex, @NotNull INode pNode)
  {
    ensureDynamicMode();
    if (containsName(pNode.getProperty().getName()))
      return;
    addNew(pIndex, pNode);
  }

  @Override
  public void addNew(@Nullable Integer pIndex, @NotNull INode pNode)
  {
    ensureDynamicMode();
    String name = pNode.getProperty().getName();
    int index = pIndex == null ? size : pIndex;
    if (index < 0 || index > size)
      throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + size);
    MappingPatch patch = auxiliary instanceof MappingPatch ? (MappingPatch) auxiliary : null;
    boolean overrideMapping = patch != null &&
        (findEntry(patch, name) != null || containsLinearName(name));
    ensureCapacity(size + 1);
    if (index < size)
      System.arraycopy(children, index, children, index + 1, size - index);
    children[index] = pNode;
    size++;
    modCount++;

    if (isTableBuilt())
    {
      int capacity = capacityFor(size);
      Object[] table = (Object[]) auxiliary;
      if (capacity > (table.length >>> 1))
        resizeTable(capacity);
      insertTableEntry(name, pNode);
    }
    else if (overrideMapping)
      setEntry(patch, name, true, pNode);
  }

  /**
   * Removes the specified node from the collection of children nodes
   *
   * @param pNode the node to be removed
   * @return {@code true} if the node was successfully removed; {@code false} otherwise
   */
  @Override
  public boolean remove(@NotNull INode pNode)
  {
    ensureDynamicMode();
    String name = pNode.getProperty().getName();
    if (isTableBuilt())
    {
      Object[] table = (Object[]) auxiliary;
      int capacity = table.length >>> 1;
      int slot = findTableSlot(table, capacity, name);
      if (slot < 0)
        return false;
      INode mappedNode = (INode) table[(slot << 1) + 1];
      deleteTableSlot(table, capacity, slot);
      if (mappedNode == null)
        return false;
      int nodeIndex = indexOfNode(pNode);
      if (nodeIndex >= 0)
        removeAt(nodeIndex);
      return true;
    }

    MappingPatch patch = auxiliary instanceof MappingPatch ? (MappingPatch) auxiliary : null;
    MappingEntry entry = patch == null ? null : findEntry(patch, name);
    if (entry != null)
    {
      if (!entry.present)
        return false;
      if (entry.node == null)
      {
        removeMappingKey(name);
        return false;
      }
    }
    else if (findLinear(name) == null)
      return false;

    // Preserve the old map/list behaviour: the name mapping is removed even if it
    // points to another node, and the list removes the first equal node.
    int nodeIndex = indexOfNode(pNode);
    if (nodeIndex >= 0)
      removeAt(nodeIndex);
    removeMappingKey(name);
    return true;
  }

  /**
   * Removes the child node at the specified index
   *
   * @param pIndex the index of the child node to be removed
   */
  @Override
  public void remove(int pIndex)
  {
    ensureDynamicMode();
    INode removedNode = get(pIndex);
    removeAt(pIndex);
    removeMappingKey(removedNode.getProperty().getName());
  }

  /**
   * Renames a property within the internal structure, updating its associated name.
   * If a property with the specified new name already exists, an exception is thrown.
   *
   * @param pPropertyDescription the property description containing the original name of the property to be renamed
   * @param pName                the new name for the property
   * @throws RuntimeException if a property with the specified new name already exists
   */
  @Override
  public void rename(@NotNull IPropertyDescription pPropertyDescription, @NotNull String pName)
  {
    ensureDynamicMode();
    if (containsName(pName))
      throw new RuntimeException("property with name '" + pName + "' already exists.");
    if (isTableBuilt())
    {
      INode node = removeTableEntry(pPropertyDescription.getName());
      assert node != null;
      insertTableEntry(pName, node);
      return;
    }
    INode node = removeMappingKey(pPropertyDescription.getName());
    assert node != null;
    putMapping(pName, node);
  }

  /**
   * Determines the index of a child node associated with the given property
   * description. This method locates the node corresponding to the given property
   * description and retrieves its position from the internal children list.
   *
   * @param pPropertyDescription the property description used to locate the associated child node
   * @return the index of the child node in the children list, or -1 if the node is not found
   */
  @Override
  public int indexOf(@NotNull IPropertyDescription pPropertyDescription)
  {
    INode node = find(pPropertyDescription);
    if (node == null)
      return -1;
    if (isStatic())
    {
      int displayIndex = staticIndexOfNode(node);
      return displayIndex;
    }
    return indexOfNode(node);
  }

  /**
   * Reorders the list of child nodes based on the provided comparator.
   * The comparator is applied to the properties of the child nodes.
   *
   * @param pComparator the comparator used to reorder the child nodes based on their properties
   */
  @Override
  public void reorder(@NotNull Comparator pComparator)
  {
    if (isStatic())
    {
      int count = size;
      if (count > 1)
      {
        StaticState state = (StaticState) auxiliary;
        int[] order = state.order();
        if (order == null)
        {
          order = new int[count];
          for (int i = 0; i < count; i++)
            order[i] = i;
          auxiliary = new OrderedStaticState(state.layout(), order);
        }
        sortIndicesStable(order, count, pComparator);
      }
      modCount++;
      return;
    }

    //noinspection unchecked
    Arrays.sort(children, 0, size, (o1, o2) -> pComparator.compare(o1.getProperty(), o2.getProperty()));
    modCount++;
  }

  /**
   * Finds a child node by its name.
   * If the node with the specified name exists, it returns that node; otherwise, it returns {@code null}.
   *
   * @param pName the name of the child node to search for
   * @return the child node with the specified name, or {@code null} if no such node exists.
   */
  @Nullable
  @Override
  public INode find(@NotNull String pName)
  {
    return findNode(pName);
  }

  /**
   * Searches for a child node that matches the specified property description.
   *
   * @param pPropertyDescription the property description containing details about the expected child node,
   *                             including property name, type, and source type
   * @return the matching child node if found and its type and source type are compatible; otherwise {@code null}
   */
  @Nullable
  @Override
  public INode find(@NotNull IPropertyDescription<?, ?> pPropertyDescription)
  {
    INode node = findNode(pPropertyDescription.getName());
    if (node == null)
      return null;
    boolean fittingTypeAndSourceType = pPropertyDescription.getType().isAssignableFrom(node.getProperty().getType()) &&
        pPropertyDescription.getSourceType().isAssignableFrom(node.getProperty().getDescription().getSourceType());
    return fittingTypeAndSourceType ? node : null;
  }

  /**
   * Retrieves the child node at the specified index in the collection of child nodes.
   *
   * @param pIndex the index of the child node to retrieve
   * @return the child node at the specified index
   */
  @NotNull
  @Override
  public INode get(int pIndex)
  {
    if (pIndex < 0 || pIndex >= size)
      throw new IndexOutOfBoundsException("Index: " + pIndex + ", Size: " + size);
    if (isStatic())
    {
      int[] order = ((StaticState) auxiliary).order();
      return children[order == null ? pIndex : order[pIndex]];
    }
    return children[pIndex];
  }

  @Override
  int size()
  {
    return size;
  }

  boolean isStaticMode()
  {
    return isStatic();
  }

  @Nullable
  private INode findNode(@Nullable String pName)
  {
    if (pName == null)
      return null;

    if (isTableBuilt())
      return findTableNode((Object[]) auxiliary, pName);
    if (isStatic())
    {
      int canonicalIndex = ((StaticState) auxiliary).layout().indexOf(pName);
      if (canonicalIndex < 0 || canonicalIndex >= children.length)
        return null;
      return children[canonicalIndex];
    }
    if (auxiliary instanceof MappingPatch)
    {
      if (size >= IMMEDIATE_INDEX_THRESHOLD)
      {
        ensureTable();
        return findTableNode((Object[]) auxiliary, pName);
      }
      return findInPatch((MappingPatch) auxiliary, pName);
    }
    if (size >= IMMEDIATE_INDEX_THRESHOLD)
    {
      ensureTable();
      return findTableNode((Object[]) auxiliary, pName);
    }
    if (size >= LINEAR_LOOKUP_THRESHOLD)
    {
      if (auxiliary == null)
      {
        auxiliary = PENDING_LOOKUP;
        return findLinear(pName);
      }
      if (auxiliary == PENDING_LOOKUP)
      {
        ensureTable();
        return findTableNode((Object[]) auxiliary, pName);
      }
    }
    return findLinear(pName);
  }

  private boolean containsName(@Nullable String pName)
  {
    if (pName == null)
      return false;
    if (isTableBuilt())
      return findTableSlot((Object[]) auxiliary, ((Object[]) auxiliary).length >>> 1, pName) >= 0;
    if (isStatic())
      return findNode(pName) != null;
    if (auxiliary instanceof MappingPatch)
    {
      if (size >= IMMEDIATE_INDEX_THRESHOLD)
      {
        ensureTable();
        return findTableSlot((Object[]) auxiliary, ((Object[]) auxiliary).length >>> 1, pName) >= 0;
      }
      return containsInPatch((MappingPatch) auxiliary, pName);
    }
    if (size >= IMMEDIATE_INDEX_THRESHOLD)
    {
      ensureTable();
      return findTableSlot((Object[]) auxiliary, ((Object[]) auxiliary).length >>> 1, pName) >= 0;
    }
    if (size >= LINEAR_LOOKUP_THRESHOLD)
    {
      if (auxiliary == null)
      {
        auxiliary = PENDING_LOOKUP;
        return containsLinearName(pName);
      }
      if (auxiliary == PENDING_LOOKUP)
      {
        ensureTable();
        return findTableSlot((Object[]) auxiliary, ((Object[]) auxiliary).length >>> 1, pName) >= 0;
      }
    }
    return containsLinearName(pName);
  }

  @Nullable
  private static INode findTableNode(@NotNull Object[] pTable, @NotNull String pName)
  {
    int slot = findTableSlot(pTable, pTable.length >>> 1, pName);
    return slot < 0 ? null : (INode) pTable[(slot << 1) + 1];
  }

  @Nullable
  private INode findLinear(@NotNull String pName)
  {
    for (int i = 0; i < size; i++)
    {
      String childName = children[i].getProperty().getName();
      if (childName == pName || pName.equals(childName))
        return children[i];
    }
    return null;
  }

  private boolean containsLinearName(@NotNull String pName)
  {
    for (int i = 0; i < size; i++)
    {
      String childName = children[i].getProperty().getName();
      if (childName == pName || pName.equals(childName))
        return true;
    }
    return false;
  }

  @Nullable
  private static MappingEntry findEntry(@NotNull MappingPatch pPatch, @NotNull String pName)
  {
    for (MappingEntry entry = pPatch.head; entry != null; entry = entry.next)
    {
      if (entry.name == pName || pName.equals(entry.name))
        return entry;
    }
    return null;
  }

  @Nullable
  private INode findInPatch(@NotNull MappingPatch pPatch, @NotNull String pName)
  {
    MappingEntry entry = findEntry(pPatch, pName);
    return entry == null ? findLinear(pName) : entry.present ? entry.node : null;
  }

  private boolean containsInPatch(@NotNull MappingPatch pPatch, @NotNull String pName)
  {
    MappingEntry entry = findEntry(pPatch, pName);
    return entry == null ? containsLinearName(pName) : entry.present;
  }

  private static void setEntry(@NotNull MappingPatch pPatch, @NotNull String pName,
                               boolean pPresent, @Nullable INode pNode)
  {
    MappingEntry entry = findEntry(pPatch, pName);
    if (entry != null)
    {
      entry.present = pPresent;
      entry.node = pNode;
    }
    else
      pPatch.head = new MappingEntry(pName, pPresent, pNode, pPatch.head);
  }

  private static void removeEntry(@NotNull MappingPatch pPatch, @NotNull String pName)
  {
    MappingEntry previous = null;
    for (MappingEntry entry = pPatch.head; entry != null; entry = entry.next)
    {
      if (entry.name == pName || pName.equals(entry.name))
      {
        if (previous == null)
          pPatch.head = entry.next;
        else
          previous.next = entry.next;
        return;
      }
      previous = entry;
    }
  }

  @Nullable
  private INode removeMappingKey(@NotNull String pName)
  {
    if (isTableBuilt())
      return removeTableEntry(pName);
    MappingPatch patch = auxiliary instanceof MappingPatch ? (MappingPatch) auxiliary : null;
    MappingEntry entry = patch == null ? null : findEntry(patch, pName);
    INode mapped = entry != null ? (entry.present ? entry.node : null) : findLinear(pName);
    if (containsLinearName(pName))
    {
      if (patch == null)
      {
        patch = new MappingPatch();
        auxiliary = patch;
      }
      setEntry(patch, pName, false, null);
    }
    else if (entry != null)
    {
      removeEntry(patch, pName);
      if (patch.head == null && auxiliary == patch)
        auxiliary = null;
    }
    return mapped;
  }

  private void putMapping(@NotNull String pName, @Nullable INode pNode)
  {
    if (isTableBuilt())
    {
      insertTableEntry(pName, pNode);
      return;
    }
    MappingPatch patch = auxiliary instanceof MappingPatch ? (MappingPatch) auxiliary : null;
    if (patch == null)
    {
      patch = new MappingPatch();
      auxiliary = patch;
    }
    setEntry(patch, pName, true, pNode);
  }

  /**
   * Removes mapping overrides that became redundant after the node's property
   * description was updated following a rename.
   */
  void reconcileMapping()
  {
    if (!(auxiliary instanceof MappingPatch))
      return;
    MappingPatch patch = (MappingPatch) auxiliary;
    MappingEntry previous = null;
    MappingEntry entry = patch.head;
    while (entry != null)
    {
      MappingEntry next = entry.next;
      boolean redundant;
      if (!entry.present)
        redundant = !containsLinearName(entry.name);
      else if (entry.node == null)
        redundant = findLinear(entry.name) == null;
      else
        redundant = findLinear(entry.name) == entry.node;
      if (redundant)
      {
        if (previous == null)
          patch.head = next;
        else
          previous.next = next;
      }
      else
        previous = entry;
      entry = next;
    }
    if (patch.head == null)
      auxiliary = null;
  }

  private int indexOfNode(@NotNull INode pNode)
  {
    for (int i = 0; i < size; i++)
    {
      if (pNode.equals(children[i]))
        return i;
    }
    return -1;
  }

  private int staticIndexOfNode(@NotNull INode pNode)
  {
    StaticState state = (StaticState) auxiliary;
    int[] order = state.order();
    if (order == null)
    {
      for (int i = 0; i < size; i++)
      {
        if (pNode.equals(children[i]))
          return i;
      }
      return -1;
    }
    for (int i = 0; i < size; i++)
    {
      if (pNode.equals(children[order[i]]))
        return i;
    }
    return -1;
  }

  private boolean isStatic()
  {
    return auxiliary instanceof StaticState;
  }

  private boolean isTableBuilt()
  {
    return auxiliary instanceof Object[] && auxiliary != PENDING_LOOKUP;
  }

  /**
   * Transitions a static container to mutable storage when a mutating operation is
   * invoked on it (the public node API normally does not do this, but the previous
   * NodeChildren implementation supported all list/map operations for every provider).
   */
  private void ensureDynamicMode()
  {
    if (!isStatic())
      return;
    INode[] oldChildren = children;
    StaticState state = (StaticState) auxiliary;
    int[] order = state.order();
    INode[] displayOrder = new INode[size];
    if (order == null)
      System.arraycopy(oldChildren, 0, displayOrder, 0, size);
    else
    {
      for (int i = 0; i < size; i++)
        displayOrder[i] = oldChildren[order[i]];
    }
    children = displayOrder;
    auxiliary = null;
  }

  private void ensureTable()
  {
    if (isTableBuilt())
      return;
    MappingPatch patch = auxiliary instanceof MappingPatch ? (MappingPatch) auxiliary : null;
    int extraEntries = 0;
    if (patch != null)
    {
      for (MappingEntry entry = patch.head; entry != null; entry = entry.next)
      {
        if (entry.present)
          extraEntries++;
      }
    }
    int capacity = capacityFor(Math.max(1, size + extraEntries));
    Object[] newTable = new Object[capacity << 1];
    for (int i = 0; i < size; i++)
    {
      INode node = children[i];
      String name = node.getProperty().getName();
      if (patch != null && findEntry(patch, name) != null)
        continue;
      if (findTableSlot(newTable, capacity, name) >= 0)
        continue;
      insertTableEntry(newTable, capacity, name, node);
    }
    if (patch != null)
    {
      for (MappingEntry entry = patch.head; entry != null; entry = entry.next)
      {
        if (entry.present)
          insertTableEntry(newTable, capacity, entry.name, entry.node);
      }
    }
    auxiliary = newTable;
  }

  private void resizeTable(int pCapacity)
  {
    Object[] oldTable = (Object[]) auxiliary;
    int oldCapacity = oldTable.length >>> 1;
    Object[] newTable = new Object[pCapacity << 1];
    for (int i = 0; i < oldCapacity; i++)
    {
      String key = (String) oldTable[i << 1];
      if (key != null)
        insertTableEntry(newTable, pCapacity, key, (INode) oldTable[(i << 1) + 1]);
    }
    auxiliary = newTable;
  }

  private void insertTableEntry(@NotNull String pName, @Nullable INode pNode)
  {
    Object[] table = (Object[]) auxiliary;
    while (!insertTableEntry(table, table.length >>> 1, pName, pNode))
    {
      resizeTable(table.length);
      table = (Object[]) auxiliary;
    }
  }

  private static boolean insertTableEntry(@NotNull Object[] pTable, int pCapacity,
                                          @NotNull String pName, @Nullable INode pNode)
  {
    int mask = pCapacity - 1;
    int slot = hash(pName) & mask;
    for (int probes = 0; probes < pCapacity; probes++)
    {
      int keyIndex = slot << 1;
      String key = (String) pTable[keyIndex];
      if (key == null)
      {
        pTable[keyIndex] = pName;
        pTable[keyIndex + 1] = pNode;
        return true;
      }
      if (key == pName || key.equals(pName))
      {
        pTable[keyIndex + 1] = pNode;
        return true;
      }
      slot = (slot + 1) & mask;
    }
    return false;
  }

  @Nullable
  private INode removeTableEntry(@NotNull String pName)
  {
    if (!isTableBuilt())
      return null;
    Object[] localTable = (Object[]) auxiliary;
    int capacity = localTable.length >>> 1;
    int slot = findTableSlot(localTable, capacity, pName);
    if (slot < 0)
      return null;
    INode removed = (INode) localTable[(slot << 1) + 1];
    deleteTableSlot(localTable, capacity, slot);
    return removed;
  }

  private static void deleteTableSlot(@NotNull Object[] pTable, int pCapacity, int pHole)
  {
    int mask = pCapacity - 1;
    int hole = pHole;
    int scan = (hole + 1) & mask;
    for (int probes = 1; probes < pCapacity; probes++)
    {
      int scanKeyIndex = scan << 1;
      if (pTable[scanKeyIndex] == null)
        break;
      String key = (String) pTable[scanKeyIndex];
      int ideal = hash(key) & mask;
      if (((hole - ideal) & mask) < ((scan - ideal) & mask))
      {
        int holeKeyIndex = hole << 1;
        pTable[holeKeyIndex] = key;
        pTable[holeKeyIndex + 1] = pTable[scanKeyIndex + 1];
        hole = scan;
      }
      scan = (scan + 1) & mask;
    }
    int holeKeyIndex = hole << 1;
    pTable[holeKeyIndex] = null;
    pTable[holeKeyIndex + 1] = null;
  }

  private static int findTableSlot(@NotNull Object[] pTable, int pCapacity, @NotNull String pName)
  {
    int mask = pCapacity - 1;
    int slot = hash(pName) & mask;
    for (int probes = 0; probes < pCapacity; probes++)
    {
      int keyIndex = slot << 1;
      String key = (String) pTable[keyIndex];
      if (key == null)
        return -1;
      if (key == pName || key.equals(pName))
        return slot;
      slot = (slot + 1) & mask;
    }
    return -1;
  }

  private static int capacityFor(int pSize)
  {
    int capacity = 4;
    while (capacity * 3 < pSize * 4)
      capacity <<= 1;
    return capacity;
  }

  private static int hash(@NotNull String pName)
  {
    int hash = pName.hashCode();
    return hash ^ (hash >>> 16);
  }

  private void ensureCapacity(int pRequired)
  {
    if (pRequired <= children.length)
      return;
    int newCapacity = children.length == 0 ? 8 : children.length + (children.length >> 1) + 1;
    if (newCapacity < pRequired)
      newCapacity = pRequired;
    children = Arrays.copyOf(children, newCapacity);
  }

  private void removeAt(int pIndex)
  {
    int newSize = size - 1;
    if (pIndex < newSize)
      System.arraycopy(children, pIndex + 1, children, pIndex, newSize - pIndex);
    children[newSize] = null;
    size = newSize;
    modCount++;
  }

  // ---------------------------------------------------------------------------
  // Static provider support
  // ---------------------------------------------------------------------------

  /**
   * Prepares an incremental static build in canonical order. Callers clear the
   * container first (matching the previous clear-then-add sequence).
   */
  void beginStaticBuild(@NotNull StaticPitLayout pLayout)
  {
    int count = pLayout.size();
    children = count == 0 ? EMPTY_NODES : new INode[count];
    size = 0;
    auxiliary = pLayout;
  }

  /**
   * Prepares an incremental static build whose display order is described by
   * {@code pCanonicalIndices} (one canonical slot per display position).
   * Callers clear the container first.
   */
  void beginStaticBuild(@NotNull StaticPitLayout pLayout, @NotNull int[] pCanonicalIndices)
  {
    int count = pLayout.size();
    children = count == 0 ? EMPTY_NODES : new INode[count];
    size = 0;
    boolean identity = true;
    for (int i = 0; i < count; i++)
    {
      if (pCanonicalIndices[i] != i)
      {
        identity = false;
        break;
      }
    }
    auxiliary = identity ? pLayout : new OrderedStaticState(pLayout, new int[count]);
  }

  /**
   * Adds one node to the static container using its canonical layout slot. Display
   * order is taken from the record built by {@link #beginStaticBuild(StaticPitLayout, int[])}.
   */
  void addBuilt(int pCanonicalIndex, @NotNull INode pNode)
  {
    children[pCanonicalIndex] = pNode;
    int[] order = ((StaticState) auxiliary).order();
    if (order != null)
      order[size] = pCanonicalIndex;
    else
      assert pCanonicalIndex == size;
    size++;
    modCount++;
  }

  /**
   * Drops the display-order indirection again if a completed build ended up in
   * canonical order.
   */
  void finishStaticBuild()
  {
    if (!isStatic())
      return;
    StaticState state = (StaticState) auxiliary;
    int[] order = state.order();
    if (order == null)
      return;
    for (int i = 0; i < size; i++)
    {
      if (order[i] != i)
        return;
    }
    auxiliary = state.layout();
  }

  private void sortIndicesStable(int[] pOrder, int pSize, @NotNull Comparator pComparator)
  {
    if (pSize <= 16)
    {
      // Insertion sort avoids temporary arrays for the typical small static providers.
      for (int i = 1; i < pSize; i++)
      {
        int value = pOrder[i];
        int j = i - 1;
        while (j >= 0 && compareIndices(pOrder[j], value, pComparator) > 0)
        {
          pOrder[j + 1] = pOrder[j];
          j--;
        }
        pOrder[j + 1] = value;
      }
      return;
    }

    int[] source = Arrays.copyOf(pOrder, pSize);
    int[] target = new int[pSize];
    for (int width = 1; width < pSize; width <<= 1)
    {
      for (int left = 0; left < pSize; left += 2 * width)
      {
        int middle = Math.min(left + width, pSize);
        int right = Math.min(left + 2 * width, pSize);
        int i = left;
        int j = middle;
        int k = left;
        while (i < middle && j < right)
        {
          if (compareIndices(source[i], source[j], pComparator) <= 0)
            target[k++] = source[i++];
          else
            target[k++] = source[j++];
        }
        while (i < middle)
          target[k++] = source[i++];
        while (j < right)
          target[k++] = source[j++];
      }
      int[] swap = source;
      source = target;
      target = swap;
    }
    System.arraycopy(source, 0, pOrder, 0, pSize);
  }

  @SuppressWarnings("unchecked")
  private int compareIndices(int pLeft, int pRight, @NotNull Comparator pComparator)
  {
    return pComparator.compare(children[pLeft].getProperty(), children[pRight].getProperty());
  }

  private static final class MappingPatch
  {
    private MappingEntry head;
  }

  private static final class MappingEntry
  {
    private final String name;
    private boolean present;
    private INode node;
    private MappingEntry next;

    private MappingEntry(String pName, boolean pPresent, @Nullable INode pNode, @Nullable MappingEntry pNext)
    {
      name = pName;
      present = pPresent;
      node = pNode;
      next = pNext;
    }
  }

  private abstract static class StaticState
  {
    abstract StaticPitLayout layout();

    @Nullable
    abstract int[] order();
  }

  private static final class OrderedStaticState extends StaticState
  {
    private final StaticPitLayout layout;
    private final int[] order;

    private OrderedStaticState(StaticPitLayout pLayout, int[] pOrder)
    {
      layout = pLayout;
      order = pOrder;
    }

    @Override
    StaticPitLayout layout()
    {
      return layout;
    }

    @Override
    int[] order()
    {
      return order;
    }
  }

  /**
   * Shared metadata for all static children containers of one provider class.
   */
  static final class StaticPitLayout extends StaticState
  {
    private static final Map<Class<? extends IPropertyPitProvider>, StaticPitLayout> LAYOUTS =
        new ConcurrentHashMap<>();

    private final IPropertyDescription[] descriptions;
    private final String[] keys;
    private final int[] values;
    private final int mask;

    private StaticPitLayout(Set<IPropertyDescription> pDescriptions)
    {
      descriptions = pDescriptions.toArray(new IPropertyDescription[0]);
      int capacity = 2;
      while (capacity < descriptions.length * 2)
        capacity <<= 1;
      keys = new String[capacity];
      values = new int[capacity];
      mask = capacity - 1;
      for (int i = 0; i < descriptions.length; i++)
      {
        String name = descriptions[i].getName();
        int slot = hash(name) & mask;
        while (keys[slot] != null)
          slot = (slot + 1) & mask;
        keys[slot] = name;
        values[slot] = i;
      }
    }

    @NotNull
    static StaticPitLayout forProvider(@NotNull Class<? extends IPropertyPitProvider> pProviderClass)
    {
      return LAYOUTS.computeIfAbsent(pProviderClass,
                                     pCls -> new StaticPitLayout(PPPIntrospector.get(pCls)));
    }

    int size()
    {
      return descriptions.length;
    }

    IPropertyDescription[] getDescriptions()
    {
      return descriptions;
    }

    int indexOf(@Nullable String pName)
    {
      if (pName == null)
        return -1;
      String[] localKeys = keys;
      int localMask = mask;
      int slot = hash(pName) & localMask;
      while (true)
      {
        String key = localKeys[slot];
        if (key == null)
          return -1;
        if (key == pName || key.equals(pName))
          return values[slot];
        slot = (slot + 1) & localMask;
      }
    }

    @Override
    StaticPitLayout layout()
    {
      return this;
    }

    @Nullable
    @Override
    int[] order()
    {
      return null;
    }
  }
}
