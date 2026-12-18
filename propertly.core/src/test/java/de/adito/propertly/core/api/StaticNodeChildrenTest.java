package de.adito.propertly.core.api;

import de.adito.propertly.core.common.PD;
import de.adito.propertly.core.common.PropertyPitEventAdapter;
import de.adito.propertly.core.spi.*;
import de.adito.propertly.core.spi.extension.AbstractPPP;
import de.adito.propertly.test.core.impl.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;

import java.awt.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the compact array-backed children storage used for static property pit providers.
 */
class StaticNodeChildrenTest
{
  private NodeChildren.StaticPitLayout layout;
  private Hierarchy<ColoredPitProvider> hierarchy;
  private INode[] nodes;

  @BeforeEach
  void setUp()
  {
    layout = NodeChildren.StaticPitLayout.forProvider(ColoredPitProvider.class);
    hierarchy = new Hierarchy<>("root", new ColoredPitProvider());
    IPropertyDescription[] descriptions = layout.getDescriptions();
    nodes = new INode[descriptions.length];
    for (int i = 0; i < descriptions.length; i++)
      nodes[i] = new Node(hierarchy, null, descriptions[i], false);
  }

  @Test
  void findAndGetByDescription()
  {
    NodeChildren children = createStatic(layout, nodes);

    for (int i = 0; i < nodes.length; i++)
    {
      IPropertyDescription description = layout.getDescriptions()[i];
      assertSame(nodes[i], children.get(i));
      assertSame(nodes[i], children.find(description.getName()));
      assertSame(nodes[i], children.find(description));
      assertEquals(i, children.indexOf(description));
      assertEquals(i, children.asList().indexOf(nodes[i]));
    }

    assertNull(children.find("doesNotExist"));
    assertNull(children.find(new PropertyDescription<>(ColoredPitProvider.class, String.class,
                                                       layout.getDescriptions()[0].getName())));
    assertNull(children.find(new PropertyDescription<>(DynamicTestPropertyPitProvider.class, Color.class,
                                                       layout.getDescriptions()[0].getName())));
    assertEquals(-1, children.indexOf(new PropertyDescription<>(ColoredPitProvider.class, String.class,
                                                                layout.getDescriptions()[0].getName())));
    assertEquals(-1, children.indexOf(new PropertyDescription<>(ColoredPitProvider.class, Color.class, "doesNotExist")));
  }

  @Test
  void listAndIteratorAreUnmodifiableAndInOrder()
  {
    NodeChildren children = createStatic(layout, nodes);

    List<INode> list = children.asList();
    assertEquals(nodes.length, list.size());
    for (int i = 0; i < nodes.length; i++)
      assertSame(nodes[i], list.get(i));
    assertTrue(list instanceof RandomAccess, "baseline unmodifiable ArrayList view is RandomAccess");

    assertThrows(UnsupportedOperationException.class, () -> list.add(nodes[0]));
    assertThrows(UnsupportedOperationException.class, () -> list.remove(0));
    assertThrows(UnsupportedOperationException.class, () -> list.set(0, nodes[0]));

    Iterator<INode> iterator = children.iterator();
    List<INode> iterated = new ArrayList<>();
    while (iterator.hasNext())
      iterated.add(iterator.next());
    assertArrayEquals(nodes, iterated.toArray());
    assertThrows(UnsupportedOperationException.class, iterator::remove);
  }

  @Test
  void reorderChangesDisplayOrderButKeepsLookup()
  {
    NodeChildren children = createStatic(layout, nodes);

    Comparator<IProperty> descending = (pLeft, pRight) -> pRight.getName().compareTo(pLeft.getName());
    children.reorder(descending);
    List<String> descendingNames = sortedDescriptionNames(Comparator.reverseOrder());
    assertDisplayOrder(children, descendingNames);

    // reorder again must stay consistent
    Comparator<IProperty> ascending = (pLeft, pRight) -> pLeft.getName().compareTo(pRight.getName());
    children.reorder(ascending);
    assertDisplayOrder(children, sortedDescriptionNames(Comparator.naturalOrder()));
  }

  private List<String> sortedDescriptionNames(Comparator<String> pComparator)
  {
    List<String> names = new ArrayList<>();
    for (IPropertyDescription description : layout.getDescriptions())
      names.add(description.getName());
    names.sort(pComparator);
    return names;
  }

  private static void assertDisplayOrder(NodeChildren pChildren, List<String> pExpectedNames)
  {
    List<INode> list = pChildren.asList();
    for (int i = 0; i < pExpectedNames.size(); i++)
    {
      String expectedName = pExpectedNames.get(i);
      INode expectedNode = pChildren.find(expectedName);
      assertNotNull(expectedNode);
      assertSame(expectedNode, pChildren.get(i));
      assertSame(expectedNode, list.get(i));
      assertEquals(i, pChildren.indexOf(expectedNode.getProperty().getDescription()));
    }
  }

  @Test
  void staticBuildPreservesDisplayOrder()
  {
    INode[] reversed = new INode[nodes.length];
    int[] canonicalIndices = new int[nodes.length];
    for (int i = 0; i < nodes.length; i++)
    {
      reversed[i] = nodes[nodes.length - 1 - i];
      canonicalIndices[i] = layout.indexOf(reversed[i].getProperty().getName());
    }

    NodeChildren children = new NodeChildren();
    children.beginStaticBuild(layout, canonicalIndices);
    for (int i = 0; i < reversed.length; i++)
      children.addBuilt(canonicalIndices[i], reversed[i]);
    children.finishStaticBuild();

    for (int i = 0; i < nodes.length; i++)
    {
      assertSame(reversed[i], children.get(i));
      assertEquals(i, children.indexOf(nodes[nodes.length - 1 - i].getProperty().getDescription()));
      assertSame(reversed[i], children.find(reversed[i].getProperty().getName()));
    }
  }

  @Test
  void clearEmptiesAllViews()
  {
    NodeChildren children = createStatic(layout, nodes);
    List<INode> list = children.asList();

    children.clear();

    assertTrue(children.asList().isEmpty());
    assertTrue(list.isEmpty());
    assertNull(children.find(layout.getDescriptions()[0].getName()));
    assertEquals(-1, children.indexOf(layout.getDescriptions()[0]));
    assertFalse(children.iterator().hasNext());
    assertThrows(IndexOutOfBoundsException.class, () -> children.get(0));
  }

  @Test
  void hierarchyUsesStaticChildrenAndSupportsReorder() throws Exception
  {
    List<INode> childrenBefore = hierarchy.getNode().getChildren();
    assertNotNull(childrenBefore);
    assertEquals(layout.size(), childrenBefore.size());
    assertEquals("de.adito.propertly.core.api.NodeChildren", readChildren(hierarchy.getNode()).getClass().getName());
    assertTrue(((NodeChildren) readChildren(hierarchy.getNode())).isStaticMode());

    hierarchy.getNode().reorder((pLeft, pRight) -> ((IProperty) pRight).getName().compareTo(((IProperty) pLeft).getName()),
                                Collections.emptySet());
    List<INode> childrenAfter = hierarchy.getNode().getChildren();
    assertNotNull(childrenAfter);
    assertEquals(sortedDescriptionNames(Comparator.reverseOrder()).get(0),
                 childrenBefore.get(0).getProperty().getName(), "captured view should stay live after reorder");
    assertEquals(sortedDescriptionNames(Comparator.reverseOrder()).get(0),
                 childrenAfter.get(0).getProperty().getName());
  }

  @Test
  void listIteratorFailsFastAndReorderInvalidatesIterators()
  {
    NodeChildren children = createStatic(layout, nodes);
    List<INode> view = children.asList();

    Iterator<INode> iterator = view.iterator();
    assertNotNull(iterator.next());
    children.reorder((pLeft, pRight) -> ((IProperty) pLeft).getName().compareTo(((IProperty) pRight).getName()));
    assertThrows(ConcurrentModificationException.class, iterator::next,
                 "iterator must fail fast after reorder");

    ListIterator<INode> listIterator = view.listIterator();
    assertNotNull(listIterator.next());
    children.clear();
    assertThrows(ConcurrentModificationException.class, listIterator::next,
                 "list iterator must fail fast after clear");
  }

  @Test
  void copyingBoundStaticProviderAddsChildrenAndSetsValuesInBaselineOrder()
  {
    Hierarchy<ColoredPitProvider> sourceHierarchy = new Hierarchy<>("source", new ColoredPitProvider());
    sourceHierarchy.getValue().getPit().setValue(ColoredPitProvider.DEFAULT_COLOR, Color.RED);
    sourceHierarchy.getValue().getPit().setValue(ColoredPitProvider.READ_ONLY_COLOR, Color.GREEN);
    sourceHierarchy.getValue().getPit().setValue(ColoredPitProvider.WRITE_ONLE_COLOR, Color.BLUE);
    sourceHierarchy.getValue().getPit().setValue(ColoredPitProvider.INACCESSIBLE_COLOR, Color.BLACK);
    sourceHierarchy.getNode().reorder((pLeft, pRight) -> ((IProperty) pRight).getName().compareTo(((IProperty) pLeft).getName()),
                                      Collections.emptySet());
    List<String> expectedOrder = new ArrayList<>();
    for (INode child : sourceHierarchy.getNode().getChildren())
      expectedOrder.add(child.getProperty().getName());

    Hierarchy<StaticContainerProvider> targetHierarchy = new Hierarchy<>("target", new StaticContainerProvider());
    INode containerNode = targetHierarchy.getNode().findNode(StaticContainerProvider.CHILD.getName());
    assertNotNull(containerNode);
    List<String> violations = new ArrayList<>();
    targetHierarchy.addStrongListener(new PropertyPitEventAdapter<IPropertyPitProvider, Object>()
    {
      @Override
      public void propertyValueWillBeChanged(@NotNull IProperty<IPropertyPitProvider, Object> pProperty, Object pOldValue,
                                             Object pNewValue,
                                             @NotNull java.util.function.Consumer<Runnable> pOnChanged,
                                             @NotNull Set<Object> pAttributes)
      {
        if (!(pProperty.getParent() instanceof ColoredPitProvider))
          return;
        List<INode> visibleChildren = containerNode.getChildren();
        List<String> visibleNames = new ArrayList<>();
        if (visibleChildren != null)
        {
          for (INode child : visibleChildren)
          {
            visibleNames.add(child.getProperty().getName());
            if (child == pProperty.getParent() || child.getProperty() == pProperty)
            {
              // current property must already be visible, all earlier properties must carry their copied values
            }
          }
        }
        int expectedIndex = expectedOrder.indexOf(pProperty.getName());
        if (visibleChildren == null || visibleChildren.size() != expectedIndex + 1 ||
            !visibleNames.equals(expectedOrder.subList(0, expectedIndex + 1)))
          violations.add("at " + pProperty.getName() + " visible=" + visibleNames + ", expected prefix=" +
                             expectedOrder.subList(0, expectedIndex + 1));
        for (int i = 0; i < expectedIndex; i++)
        {
          INode visibleChild = visibleChildren.get(i);
          if (visibleChild.getValue() == null)
            violations.add("earlier child " + visibleChild.getProperty().getName() + " had no value yet at " +
                               pProperty.getName());
        }
      }
    });

    targetHierarchy.getValue().setValue(StaticContainerProvider.CHILD, sourceHierarchy.getValue());

    assertTrue(violations.isEmpty(), "copy must add and set children one by one like the baseline: " + violations);
    List<INode> copiedChildren = containerNode.getChildren();
    assertNotNull(copiedChildren);
    assertEquals(expectedOrder.size(), copiedChildren.size());
    for (int i = 0; i < copiedChildren.size(); i++)
    {
      assertEquals(expectedOrder.get(i), copiedChildren.get(i).getProperty().getName());
      assertNotNull(copiedChildren.get(i).getValue());
    }
  }

  @Test
  void copyingBoundStaticProviderKeepsStaticStorageAndDisplayOrder() throws Exception
  {
    hierarchy.getNode().reorder((pLeft, pRight) -> ((IProperty) pRight).getName().compareTo(((IProperty) pLeft).getName()),
                                Collections.emptySet());
    ColoredPitProvider source = hierarchy.getValue();
    List<String> expectedNames = new ArrayList<>();
    for (INode child : hierarchy.getNode().getChildren())
      expectedNames.add(child.getProperty().getName());

    Hierarchy<StaticContainerProvider> targetHierarchy = new Hierarchy<>("target", new StaticContainerProvider());
    StaticContainerProvider target = targetHierarchy.getValue();
    target.setValue(StaticContainerProvider.CHILD, source);

    INode containerNode = targetHierarchy.getNode().findNode(StaticContainerProvider.CHILD.getName());
    assertNotNull(containerNode);
    assertEquals("de.adito.propertly.core.api.NodeChildren", readChildren(containerNode).getClass().getName());
    assertTrue(((NodeChildren) readChildren(containerNode)).isStaticMode());

    List<String> copiedNames = new ArrayList<>();
    for (INode child : containerNode.getChildren())
      copiedNames.add(child.getProperty().getName());
    assertEquals(expectedNames, copiedNames);
  }

  @Test
  void settingStaticProviderAgainReusesContainerAndKeepsCapturedViewLive() throws Exception
  {
    Hierarchy<StaticContainerProvider> targetHierarchy = new Hierarchy<>("target", new StaticContainerProvider());
    StaticContainerProvider target = targetHierarchy.getValue();
    Hierarchy<ColoredPitProvider> firstSource = new Hierarchy<>("first", new ColoredPitProvider());
    firstSource.getNode().reorder((pLeft, pRight) ->
                                      ((IProperty) pRight).getName().compareTo(((IProperty) pLeft).getName()),
                                  Collections.emptySet());
    target.setValue(StaticContainerProvider.CHILD, firstSource.getValue());

    INode containerNode = targetHierarchy.getNode().findNode(StaticContainerProvider.CHILD.getName());
    assertNotNull(containerNode);
    Object containerBefore = readChildren(containerNode);
    List<INode> capturedView = containerNode.getChildren();
    assertNotNull(capturedView);
    List<String> firstNames = new ArrayList<>();
    for (INode child : capturedView)
      firstNames.add(child.getProperty().getName());

    Hierarchy<ColoredPitProvider> secondSource = new Hierarchy<>("second", new ColoredPitProvider());
    target.setValue(StaticContainerProvider.CHILD, secondSource.getValue());

    Object containerAfter = readChildren(containerNode);
    assertSame(containerBefore, containerAfter, "static children container should be reused");
    List<String> secondNames = new ArrayList<>();
    for (INode child : containerNode.getChildren())
      secondNames.add(child.getProperty().getName());
    List<String> capturedNames = new ArrayList<>();
    for (INode child : capturedView)
      capturedNames.add(child.getProperty().getName());
    assertEquals(secondNames, capturedNames, "captured children view must remain live after replacement");
    assertEquals(layout.size(), capturedView.size());
  }

  @Test
  void capturedChildrenViewStaysLiveWhenProviderKindChangesAndDetachesOnLeaf()
  {
    Hierarchy<AnyChildProvider> targetHierarchy = new Hierarchy<>("target", new AnyChildProvider());
    AnyChildProvider target = targetHierarchy.getValue();
    INode containerNode = targetHierarchy.getNode().findNode(AnyChildProvider.CHILD.getName());
    assertNotNull(containerNode);

    target.setValue(AnyChildProvider.CHILD, new ColoredPitProvider());
    List<INode> capturedView = containerNode.getChildren();
    assertNotNull(capturedView);
    assertEquals(layout.size(), capturedView.size());

    Hierarchy<DynamicTestPropertyPitProvider> dynamicSource =
        new Hierarchy<>("dynamic", new DynamicTestPropertyPitProvider());
    dynamicSource.getValue().addProperty("dyn", Color.RED);
    target.setValue(AnyChildProvider.CHILD, dynamicSource.getValue());
    assertEquals(1, capturedView.size(), "captured view must follow the reused logical children list across storage kinds");
    assertEquals("dyn", capturedView.get(0).getProperty().getName());

    INode oldChild = capturedView.get(0);
    target.setValue(AnyChildProvider.CHILD, null);
    assertEquals(1, capturedView.size(), "leaf transition must retain the old list content like the baseline");
    assertSame(oldChild, capturedView.get(0));
    assertFalse(oldChild.isValid(), "old child nodes are invalidated when the provider value is removed");

    target.setValue(AnyChildProvider.CHILD, new ColoredPitProvider());
    assertEquals(1, capturedView.size(), "view captured before a leaf must stay on the old list");
    assertSame(oldChild, capturedView.get(0));
    List<INode> currentView = containerNode.getChildren();
    assertNotNull(currentView);
    assertEquals(layout.size(), currentView.size());
  }

  @Test
  void concurrentLayoutLookupIsThreadSafe() throws Exception
  {
    int threadCount = 8;
    java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(threadCount);
    try
    {
      List<java.util.concurrent.Future<NodeChildren.StaticPitLayout>> futures = new ArrayList<>();
      for (int i = 0; i < threadCount; i++)
        futures.add(executor.submit(() -> NodeChildren.StaticPitLayout.forProvider(ColoredPitProvider.class)));
      NodeChildren.StaticPitLayout first = futures.get(0).get();
      for (java.util.concurrent.Future<NodeChildren.StaticPitLayout> future : futures)
        assertSame(first, future.get());
    }
    finally
    {
      executor.shutdownNow();
    }
  }

  private static NodeChildren createStatic(NodeChildren.StaticPitLayout pLayout, INode[] pNodes)
  {
    NodeChildren children = new NodeChildren();
    children.beginStaticBuild(pLayout);
    for (int i = 0; i < pNodes.length; i++)
      children.addBuilt(i, pNodes[i]);
    children.finishStaticBuild();
    return children;
  }

  private static Object readChildren(INode pNode) throws Exception
  {
    Field field = Node.class.getDeclaredField("children");
    field.setAccessible(true);
    return field.get(pNode);
  }

  public static class StaticContainerProvider
      extends AbstractPPP<IPropertyPitProvider, StaticContainerProvider, ColoredPitProvider>
  {
    public static final IPropertyDescription<StaticContainerProvider, ColoredPitProvider> CHILD =
        PD.create(StaticContainerProvider.class);
  }

  public static class AnyChildProvider
      extends AbstractPPP<IPropertyPitProvider, AnyChildProvider, IPropertyPitProvider>
  {
    public static final IPropertyDescription<AnyChildProvider, IPropertyPitProvider> CHILD =
        PD.create(AnyChildProvider.class);
  }
}
