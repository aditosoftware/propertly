package de.adito.propertly.core.api;

import de.adito.propertly.core.spi.*;
import de.adito.propertly.test.core.impl.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.awt.Color;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test class for {@link NodeChildren}.
 *
 * @author r.hartinger, 07.12.2022
 */
class NodeChildrenTest
{
  private NodeChildren nodeChildren;

  /**
   * Creates before each test the node children with two elements. These elements have the names {@code MyFirstNode} and {@code AnotherNode}.
   */
  @BeforeEach
  void setUp()
  {
    nodeChildren = new NodeChildren();
    nodeChildren.add(createSimpleNode("MyFirstNode"));
    nodeChildren.add(createSimpleNode("AnotherNode"));
  }

  /**
   * Utility method for creating a simple node with the given name.
   *
   * @param pName the name of the node
   * @return the created node
   */
  @NotNull
  private INode createSimpleNode(@NotNull String pName)
  {
    Hierarchy<ColoredPitProvider> hierarchyColored = new Hierarchy<>(pName, new ColoredPitProvider());
    return new Node(hierarchyColored, null, hierarchyColored.getProperty().getDescription(), false);
  }

  /**
   * Tests {@link NodeChildren#clear()}.
   */
  @Nested
  class Clear
  {
    /**
     * Ensures that {@link NodeChildren#clear()} removes all elements and leaves no iteration results.
     */
    @Test
    void shouldRemoveAllElements()
    {
      nodeChildren.clear();

      assertAll(
          () -> assertTrue(nodeChildren.asList().isEmpty(), "asList must be empty after clear"),
          () -> assertFalse(nodeChildren.iterator().hasNext(), "iterator must have no next after clear")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#add(INode)} and {@link NodeChildren#add(Integer, INode)}.
   */
  @Nested
  class Add
  {
    /**
     * Verifies that {@link NodeChildren#add(INode)} appends a unique element at the end.
     */
    @Test
    void shouldAppendUnique()
    {
      INode third = createSimpleNode("Third");
      nodeChildren.add(third);

      assertAll(
          () -> assertEquals(3, nodeChildren.asList().size(), "size must be 3 after append"),
          () -> assertEquals(third, nodeChildren.get(2), "appended element must be at last index"),
          () -> assertNotNull(nodeChildren.find("Third"), "find must return appended element by name")
      );
    }

    /**
     * Verifies that {@link NodeChildren#add(INode)} ignores duplicate names without modifying the list.
     */
    @Test
    void shouldIgnoreDuplicate()
    {
      nodeChildren.add(createSimpleNode("MyFirstNode"));

      assertAll(
          () -> assertEquals(2, nodeChildren.asList().size(), "size must stay 2 when duplicate is added"),
          () -> assertEquals("MyFirstNode", nodeChildren.get(0).getProperty().getName(), "first element must remain MyFirstNode"),
          () -> assertEquals("AnotherNode", nodeChildren.get(1).getProperty().getName(), "second element must remain AnotherNode")
      );
    }

    /**
     * Inserts a node at a specific index using {@link NodeChildren#add(Integer, INode)}.
     */
    @Test
    void shouldInsertAtIndex()
    {
      INode inserted = createSimpleNode("Inserted");
      nodeChildren.add(0, inserted);

      assertAll(
          () -> assertEquals(3, nodeChildren.asList().size(), "size must be 3 after insert"),
          () -> assertEquals(inserted, nodeChildren.get(0), "inserted node must be at index 0"),
          () -> assertEquals("MyFirstNode", nodeChildren.get(1).getProperty().getName(), "former index 0 must move to 1"),
          () -> assertEquals("AnotherNode", nodeChildren.get(2).getProperty().getName(), "former index 1 must move to 2")
      );
    }

    /**
     * Verifies {@link NodeChildren#add(Integer, INode)} throws on out-of-bounds index.
     */
    @Test
    void shouldThrowOnOutOfBounds()
    {
      INode node = createSimpleNode("X");

      assertAll(
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.add(-1, node), "negative index must throw"),
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.add(5, node), "too large index must throw")
      );
    }

    /**
     * Verifies that {@link NodeChildren#add(Integer, INode)} ignores a duplicate name.
     */
    @Test
    void shouldIgnoreDuplicateName()
    {
      nodeChildren.add(0, createSimpleNode("AnotherNode"));

      assertAll(
          () -> assertEquals(2, nodeChildren.asList().size(), "size must remain 2 when duplicate is inserted"),
          () -> assertEquals("MyFirstNode", nodeChildren.get(0).getProperty().getName(), "order must remain unchanged at index 0"),
          () -> assertEquals("AnotherNode", nodeChildren.get(1).getProperty().getName(), "order must remain unchanged at index 1")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#remove(INode)} and {@link NodeChildren#remove(int)}
   */
  @Nested
  class Remove
  {
    /**
     * Ensures {@link NodeChildren#remove(INode)} deletes an existing node and updates lookup.
     */
    @Test
    void shouldRemoveExisting()
    {
      INode victim = nodeChildren.get(0);
      boolean removed = nodeChildren.remove(victim);

      assertAll(
          () -> assertTrue(removed, "remove must return true for existing node"),
          () -> assertNull(nodeChildren.find("MyFirstNode"), "old name must no longer be found"),
          () -> assertEquals(1, nodeChildren.asList().size(), "size must be 1 after removal"),
          () -> assertEquals("AnotherNode", nodeChildren.get(0).getProperty().getName(), "remaining element must be AnotherNode")
      );
    }

    /**
     * Ensures {@link NodeChildren#remove(INode)} returns false for foreign nodes and keeps list unchanged.
     */
    @Test
    void shouldReturnFalseForForeignNode()
    {
      boolean removed = nodeChildren.remove(createSimpleNode("Foreign"));

      assertAll(
          () -> assertFalse(removed, "remove must return false for foreign node"),
          () -> assertEquals(2, nodeChildren.asList().size(), "size must remain 2")
      );
    }

    /**
     * Removes a node by index using {@link NodeChildren#remove(int)}.
     */
    @Test
    void shouldRemoveAtIndex()
    {
      nodeChildren.remove(0);

      assertAll(
          () -> assertEquals(1, nodeChildren.asList().size(), "size must be 1 after removal"),
          () -> assertNull(nodeChildren.find("MyFirstNode"), "removed element must not be found"),
          () -> assertNotNull(nodeChildren.find("AnotherNode"), "other element must still be present")
      );
    }

    /**
     * Verifies {@link NodeChildren#remove(int)} throws for invalid index.
     */
    @Test
    void shouldThrowOnInvalidIndex()
    {
      assertAll(
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.remove(-1), "negative index must throw"),
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.remove(2), "too large index must throw")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#rename(IPropertyDescription, String)}.
   */
  @Nested
  class Rename
  {
    private INode existingNode;
    private IPropertyDescription<?, ?> existingNodeDescription;

    @BeforeEach
    void setUp()
    {
      // build index map first to satisfy internal assertion in rename()
      existingNode = nodeChildren.find("MyFirstNode");
      assertNotNull(existingNode, "precondition: node must exist");
      existingNodeDescription = existingNode.getProperty().getDescription();
      assertTrue(nodeChildren.indexOf(existingNodeDescription) >= 0, "precondition: index must be known");
    }

    /**
     * Renames an element using {@link NodeChildren#rename(IPropertyDescription, String)} and keeps the same node.
     */
    @Test
    void shouldRenameToNewName()
    {
      nodeChildren.rename(existingNodeDescription, "Renamed");

      assertAll(
          () -> assertNull(nodeChildren.find("MyFirstNode"), "old name must no longer resolve"),
          () -> assertEquals(existingNode, nodeChildren.find("Renamed"), "new name must resolve to same node instance")
      );
    }

    /**
     * Verifies {@link NodeChildren#rename(IPropertyDescription, String)} throws on duplicate target name.
     */
    @Test
    void shouldThrowOnDuplicateTarget()
    {
      assertThrows(RuntimeException.class,
                   () -> nodeChildren.rename(existingNodeDescription, "AnotherNode"),
                   "renaming to existing name must throw");
    }

    /**
     * Ensures the index for the old description is unknown after {@link NodeChildren#rename(IPropertyDescription, String)}.
     */
    @Test
    void indexOfWithOldDescriptionShouldBeUnknownAfterRename()
    {
      int before = nodeChildren.indexOf(existingNodeDescription);
      nodeChildren.rename(existingNodeDescription, "Renamed");

      assertAll(
          () -> assertTrue(before >= 0, "precondition: index must be known before rename"),
          () -> assertEquals(-1, nodeChildren.indexOf(existingNodeDescription), "old description must no longer resolve to an index")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#indexOf(IPropertyDescription)}.
   */
  @Nested
  class IndexOf
  {
    /**
     * Existing descriptions should return their current indices in {@link NodeChildren#indexOf(IPropertyDescription)}.
     */
    @Test
    void shouldReturnIndexForExisting()
    {
      IPropertyDescription<?, ?> descriptionNode0 = nodeChildren.get(0).getProperty().getDescription();
      IPropertyDescription<?, ?> descriptionNode1 = nodeChildren.get(1).getProperty().getDescription();

      assertAll(
          () -> assertEquals(0, nodeChildren.indexOf(descriptionNode0), "first description must map to index 0"),
          () -> assertEquals(1, nodeChildren.indexOf(descriptionNode1), "second description must map to index 1")
      );
    }

    /**
     * Unknown descriptions should return -1 in {@link NodeChildren#indexOf(IPropertyDescription)}.
     */
    @Test
    void shouldReturnMinusOneForUnknown()
    {
      INode foreign = createSimpleNode("Foreign");
      assertEquals(-1, nodeChildren.indexOf(foreign.getProperty().getDescription()),
                   "unknown description must return -1");
    }

    /**
     * Indices should reflect reordering after {@link NodeChildren#reorder(Comparator)}.
     */
    @Test
    void shouldReflectReorder()
    {
      nodeChildren.add(createSimpleNode("Zed"));
      nodeChildren.add(createSimpleNode("Alpha"));

      nodeChildren.reorder(Comparator.comparing(pProperty -> ((IProperty<?, ?>) pProperty).getName()));

      assertAll(
          () -> assertEquals("Alpha", nodeChildren.get(0).getProperty().getName(), "index 0 must be Alpha"),
          () -> assertEquals("AnotherNode", nodeChildren.get(1).getProperty().getName(), "index 1 must be AnotherNode"),
          () -> assertEquals("MyFirstNode", nodeChildren.get(2).getProperty().getName(), "index 2 must be MyFirstNode"),
          () -> assertEquals("Zed", nodeChildren.get(3).getProperty().getName(), "index 3 must be Zed"),
          () -> assertEquals(0, nodeChildren.indexOf(nodeChildren.get(0).getProperty().getDescription()),
                             "description of first element must resolve to index 0")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#reorder(Comparator)}.
   */
  @Nested
  class Reorder
  {
    /**
     * Sorting ascending by property name should order elements lexicographically via {@link NodeChildren#reorder(Comparator)}.
     */
    @Test
    void shouldSortAscendingByName()
    {
      nodeChildren.add(createSimpleNode("Zed"));
      nodeChildren.add(createSimpleNode("Alpha"));

      nodeChildren.reorder(Comparator.comparing(pProperty -> ((IProperty<?, ?>) pProperty).getName()));

      List<String> names = new ArrayList<>();
      for (INode child : nodeChildren)
        names.add(child.getProperty().getName());

      assertEquals(Arrays.asList("Alpha", "AnotherNode", "MyFirstNode", "Zed"), names,
                   "ascending reorder must produce expected name order");
    }

    /**
     * Sorting descending by property name should reverse order via {@link NodeChildren#reorder(Comparator)}.
     */
    @Test
    void shouldSortDescendingByName()
    {
      nodeChildren.add(createSimpleNode("Zed"));
      nodeChildren.add(createSimpleNode("Alpha"));

      nodeChildren.reorder((pProperty1, pProperty2) -> {
        String nameProperty1 = ((IProperty<?, ?>) pProperty1).getName();
        String nameProperty2 = ((IProperty<?, ?>) pProperty2).getName();
        return -nameProperty1.compareTo(nameProperty2);
      });

      List<String> names = new ArrayList<>();
      for (INode child : nodeChildren)
        names.add(child.getProperty().getName());

      assertEquals(Arrays.asList("Zed", "MyFirstNode", "AnotherNode", "Alpha"), names,
                   "descending reorder must produce expected name order");
    }
  }

  /**
   * Tests {@link NodeChildren#asList()}.
   */
  @Nested
  class AsList
  {
    /**
     * Confirms {@link NodeChildren#asList()} returns an unmodifiable view that reflects current state.
     */
    @Test
    void shouldReturnUnmodifiableView()
    {
      List<INode> view = nodeChildren.asList();

      assertAll(
          () -> assertEquals(2, view.size(), "initial view size must be 2"),
          () -> assertThrows(UnsupportedOperationException.class, () -> view.add(createSimpleNode("X")), "view must be unmodifiable"),
          () -> {
            nodeChildren.add(createSimpleNode("Later"));
            assertEquals(3, nodeChildren.asList().size(), "view content must reflect underlying list changes");
          }
      );
    }

    @Test
    void shouldBeRandomAccessAndFailFastLikeBaselineList()
    {
      List<INode> view = nodeChildren.asList();
      assertTrue(view instanceof RandomAccess, "baseline unmodifiable ArrayList view is RandomAccess");

      Iterator<INode> iterator = view.iterator();
      assertNotNull(iterator.next());
      nodeChildren.add(createSimpleNode("ConcurrentChange"));
      assertThrows(ConcurrentModificationException.class, iterator::next,
                   "iterator must fail fast after structural modification");

      ListIterator<INode> listIterator = view.listIterator();
      assertNotNull(listIterator.next());
      nodeChildren.remove(0);
      assertThrows(ConcurrentModificationException.class, listIterator::next,
                   "list iterator must fail fast after structural modification");
    }

    @Test
    void subListShouldBeUnmodifiableRandomAccessAndFailFastLikeBaselineList()
    {
      List<INode> view = nodeChildren.asList();
      List<INode> subList = view.subList(0, 1);

      assertAll(
          () -> assertTrue(subList instanceof RandomAccess, "baseline unmodifiable subList view is RandomAccess"),
          () -> assertEquals(1, subList.size(), "subList size must match selected range"),
          () -> assertEquals("MyFirstNode", subList.get(0).getProperty().getName(), "subList must expose selected range"),
          () -> assertThrows(UnsupportedOperationException.class, () -> subList.set(0, createSimpleNode("X")),
                             "subList must be unmodifiable"),
          () -> assertThrows(IndexOutOfBoundsException.class, () -> view.subList(-1, 1), "negative fromIndex must throw"),
          () -> assertThrows(IllegalArgumentException.class, () -> view.subList(1, 0), "fromIndex after toIndex must throw")
      );

      List<INode> nested = subList.subList(0, 1);
      nodeChildren.add(createSimpleNode("ConcurrentChange"));

      assertAll(
          () -> assertThrows(ConcurrentModificationException.class, subList::size,
                             "subList size must fail fast after structural modification"),
          () -> assertThrows(ConcurrentModificationException.class, () -> subList.get(0),
                             "subList access must fail fast after structural modification"),
          () -> assertThrows(ConcurrentModificationException.class, subList::iterator,
                             "subList iterator creation must fail fast after structural modification"),
          () -> assertThrows(ConcurrentModificationException.class, subList::listIterator,
                             "subList list iterator creation must fail fast after structural modification"),
          () -> assertThrows(ConcurrentModificationException.class, nested::size,
                             "nested subList must fail fast after structural modification")
      );
    }
  }

  /**
   * Tests {@link NodeChildren#find(String)} and {@link NodeChildren#find(IPropertyDescription)}.
   */
  @Nested
  class Find
  {
    /**
     * The given arguments (names in normal case) should find an element.
     *
     * @param pName the name of the element
     */
    @ParameterizedTest
    @ValueSource(strings = {"MyFirstNode", "AnotherNode"})
    void shouldFind(@NotNull String pName)
    {
      assertNotNull(nodeChildren.find(pName));
    }

    /**
     * The given arguments (other cases, other values, null and empty) should not find an element.
     *
     * @param pName the name of the element
     */
    @ParameterizedTest
    @EmptySource
    @ValueSource(strings = {"myfirstnode", "MYFIRSTNODE", "anothernode", "ANOTHERNODE", "SomeOtherNode", "DEFAULT_COLOR"})
    void shouldNotFind(@NotNull String pName)
    {
      assertNull(nodeChildren.find(pName), "unknown or case-variant name must not resolve");
    }

    /**
     * Renaming should allow finding by the new name via {@link NodeChildren#find(String)}.
     */
    @Test
    void shouldFindAfterRename()
    {
      INode firstNode = nodeChildren.find("MyFirstNode");
      assertNotNull(firstNode, "precondition: node must exist");

      // ensure index map is built before rename (rename relies on a non-null index)
      assertTrue(nodeChildren.indexOf(firstNode.getProperty().getDescription()) >= 0, "precondition: index must be known");

      nodeChildren.rename(firstNode.getProperty().getDescription(), "Renamed");

      assertAll(
          "find by new name after rename",
          () -> assertNull(nodeChildren.find("MyFirstNode"), "old name must not resolve"),
          () -> assertEquals(firstNode, nodeChildren.find("Renamed"), "new name must resolve to same node instance")
      );
    }

    /**
     * Finds a node by matching description using {@link NodeChildren#find(IPropertyDescription)}.
     */
    @Test
    void shouldFindWithMatchingDescription()
    {
      INode firstNode = nodeChildren.get(0);
      assertEquals(firstNode, nodeChildren.find(firstNode.getProperty().getDescription()),
                   "matching description must return the corresponding node");
    }

    /**
     * Unknown description name should not return a node in {@link NodeChildren#find(IPropertyDescription)}.
     */
    @Test
    void shouldNotFindWithUnknownDescription()
    {
      INode foreign = createSimpleNode("Foreign");
      assertNull(nodeChildren.find(foreign.getProperty().getDescription()),
                 "unknown description must not resolve to an existing node");
    }
  }

  /**
   * Tests {@link NodeChildren#get(int)}.
   */
  @Nested
  class Get
  {
    /**
     * A valid index should return the node at that position via {@link NodeChildren#get(int)}.
     */
    @Test
    void shouldReturnNodeAtIndex()
    {
      assertAll(
          () -> assertEquals("MyFirstNode", nodeChildren.get(0).getProperty().getName(), "index 0 must be MyFirstNode"),
          () -> assertEquals("AnotherNode", nodeChildren.get(1).getProperty().getName(), "index 1 must be AnotherNode")
      );
    }

    /**
     * An invalid index should throw an exception in {@link NodeChildren#get(int)}.
     */
    @Test
    void shouldThrowOnInvalidIndex()
    {
      assertAll(
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.get(-1), "negative index must throw"),
          () -> assertThrows(IndexOutOfBoundsException.class, () -> nodeChildren.get(2), "too large index must throw")
      );
    }
  }

  /**
   * Tests that storage scales when the backing array has to grow and that all
   * views stay live across growth.
   */
  @Nested
  class GrowthAndLargeCollections
  {
    @Test
    void shouldFindAndUpdateManyChildren()
    {
      List<INode> view = nodeChildren.asList();
      List<INode> expected = new ArrayList<>();
      expected.add(nodeChildren.get(0));
      expected.add(nodeChildren.get(1));
      for (int i = 0; i < 40; i++)
      {
        INode child = createSimpleNode("Child" + i);
        nodeChildren.add(child);
        expected.add(child);
        assertNotNull(nodeChildren.find("Child" + i), "new child must be found");
      }

      assertAll(
          () -> assertEquals(42, view.size(), "live view must reflect grown storage"),
          () -> assertEquals(expected, view, "live view must expose all children in insertion order"),
          () -> assertEquals(41, nodeChildren.indexOf(expected.get(41).getProperty().getDescription()),
                             "index lookup must work for grown storage"),
          () -> assertNull(nodeChildren.find("missing"), "unknown names must not be found")
      );

      nodeChildren.add(createSimpleNode("Child0"));
      assertEquals(42, view.size(), "duplicate names must still be ignored");

      INode middle = expected.get(20);
      assertTrue(nodeChildren.remove(middle));
      assertNull(nodeChildren.find("Child18"));
      assertEquals(41, view.size());
      assertEquals(19, nodeChildren.indexOf(expected.get(19).getProperty().getDescription()));

      nodeChildren.rename(expected.get(10).getProperty().getDescription(), "RenamedChild");
      assertSame(expected.get(10), nodeChildren.find("RenamedChild"));
      assertNull(nodeChildren.find("Child8"));
    }

    @Test
    void shouldRenameWithoutPriorLookup()
    {
      INode renamed = nodeChildren.get(0);
      nodeChildren.rename(renamed.getProperty().getDescription(), "DirectRename");

      assertAll(
          () -> assertSame(renamed, nodeChildren.find("DirectRename"), "renamed child must be found"),
          () -> assertNull(nodeChildren.find("MyFirstNode"), "old name must not resolve")
      );
    }

    @Test
    void indexedLookupStaysConsistentAcrossResizeAndDeletion()
    {
      NodeChildren children = new NodeChildren();
      List<String> names = Arrays.asList("Aa", "BB", "Alpha", "Beta", "Gamma", "Delta", "Epsilon",
                                         "Zeta", "Eta", "Theta", "Iota", "Kappa");
      List<INode> nodes = new ArrayList<>();
      for (String name : names)
      {
        INode node = createSimpleNode(name);
        nodes.add(node);
        children.add(node);
      }
      // force creation of the compact index
      for (String name : names)
        assertNotNull(children.find(name), "precondition: " + name + " must be found");

      // remove the first element of collision clusters and keep verifying all remaining entries
      for (int i = 0; i < names.size(); i += 2)
      {
        assertTrue(children.remove(nodes.get(i)));
        assertNull(children.find(names.get(i)));
        for (int j = i + 1; j < names.size(); j += 2)
          assertSame(nodes.get(j), children.find(names.get(j)), "remaining child must stay reachable: " + names.get(j));
      }

      children.add(createSimpleNode("Final"));
      assertNotNull(children.find("Final"));
      assertNotNull(children.find(names.get(names.size() - 1)));
    }

    @Test
    void removingForeignNodeWithExistingNameKeepsListButDropsNameMapping()
    {
      INode original = nodeChildren.get(0);
      INode other = nodeChildren.get(1);
      INode foreign = createSimpleNode(original.getProperty().getName());

      assertTrue(nodeChildren.remove(foreign));
      assertAll(
          () -> assertEquals(2, nodeChildren.asList().size(), "list entry must stay untouched"),
          () -> assertSame(original, nodeChildren.get(0), "original node must stay in list"),
          () -> assertNull(nodeChildren.find(original.getProperty().getName()), "name mapping must be dropped"),
          () -> assertSame(other, nodeChildren.find(other.getProperty().getName()))
      );

      INode replacement = createSimpleNode(original.getProperty().getName());
      nodeChildren.add(replacement);
      assertAll(
          () -> assertEquals(3, nodeChildren.asList().size(), "same name can be added again"),
          () -> assertSame(replacement, nodeChildren.find(replacement.getProperty().getName()))
      );
    }

    @Test
    void removeFollowsNameMappingEvenWhenMappedNodeIsNoLongerInList()
    {
      NodeChildren children = new NodeChildren();
      INode original = createSimpleNode("OriginalName");
      children.add(original);
      children.rename(original.getProperty().getDescription(), "RenamedMapping");
      children.remove(0);

      assertAll(
          () -> assertTrue(children.asList().isEmpty()),
          () -> assertSame(original, children.find("RenamedMapping"), "mapping survives index removal like the old map"),
          () -> assertNull(children.find("OriginalName"))
      );

      INode foreign = createSimpleNode("RenamedMapping");
      assertTrue(children.remove(foreign), "mapping name must report success even if the node is not in the list");
      assertNull(children.find("RenamedMapping"));
    }

    @Test
    void mappingOverridesSurvivePromotionToCompactIndex()
    {
      NodeChildren children = new NodeChildren();
      INode original = createSimpleNode("OriginalName");
      INode other = createSimpleNode("OtherName");
      children.add(original);
      children.add(other);
      assertTrue(children.remove(createSimpleNode("OriginalName")));
      INode replacement = createSimpleNode("OriginalName");
      children.add(replacement);
      children.rename(replacement.getProperty().getDescription(), "RenamedMapping");
      for (int i = 0; i < 10; i++)
        children.add(createSimpleNode("Bulk" + i));

      assertAll(
          () -> assertNull(children.find("OriginalName")),
          () -> assertSame(replacement, children.find("RenamedMapping")),
          () -> assertSame(other, children.find("OtherName")),
          () -> assertEquals(13, children.asList().size())
      );
    }

    @Test
    void renameRejectsExistingMappingNameEvenWhenMappedNodeIsNoLongerInList()
    {
      NodeChildren children = new NodeChildren();
      INode original = createSimpleNode("OriginalName");
      INode other = createSimpleNode("OtherName");
      children.add(original);
      children.add(other);
      children.rename(original.getProperty().getDescription(), "RenamedMapping");
      children.remove(0);

      RuntimeException exception = assertThrows(RuntimeException.class,
                                               () -> children.rename(other.getProperty().getDescription(), "RenamedMapping"));
      assertTrue(exception.getMessage().contains("already exists"), "existing mapping name must be rejected");
    }

    @Test
    void shouldCheckTypeAndSourceTypeOnFindByDescription()
    {
      INode first = nodeChildren.get(0);
      IPropertyDescription<?, ?> matching = first.getProperty().getDescription();
      IPropertyDescription<?, ?> wrongType = new PropertyDescription<>(ColoredPitProvider.class, String.class,
                                                                      matching.getName());
      IPropertyDescription<?, ?> wrongSource = new PropertyDescription<>(DynamicTestPropertyPitProvider.class, Color.class,
                                                                         matching.getName());

      assertAll(
          () -> assertSame(first, nodeChildren.find(matching)),
          () -> assertNull(nodeChildren.find(wrongType)),
          () -> assertNull(nodeChildren.find(wrongSource)),
          () -> assertEquals(-1, nodeChildren.indexOf(wrongType)),
          () -> assertEquals(-1, nodeChildren.indexOf(wrongSource))
      );
    }
  }

  /**
   * Tests {@link NodeChildren#iterator()}.
   */
  @Nested
  class IteratorTests
  {
    /**
     * Iteration should traverse elements in list order via {@link NodeChildren#iterator()}.
     */
    @Test
    void shouldIterateInOrder()
    {
      List<String> names = new ArrayList<>();
      for (INode child : nodeChildren)
        names.add(child.getProperty().getName());
      assertEquals(Arrays.asList("MyFirstNode", "AnotherNode"), names, "iterator must traverse in list order");
    }

    /**
     * Removing via iterator must not be supported for the unmodifiable view returned by {@link NodeChildren#iterator()}.
     */
    @Test
    void shouldNotSupportRemove()
    {
      Iterator<INode> it = nodeChildren.iterator();
      it.next();
      assertThrows(UnsupportedOperationException.class, it::remove, "iterator remove must throw");
    }
  }
}