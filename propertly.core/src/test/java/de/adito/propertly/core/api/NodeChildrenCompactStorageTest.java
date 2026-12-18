package de.adito.propertly.core.api;

import de.adito.propertly.test.core.impl.ColoredPitProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the memory-friendly storage of {@link NodeChildren}: no eager map/list,
 * no map allocation for small dynamic providers and only a compact index array
 * once repeated lookups need it.
 */
class NodeChildrenCompactStorageTest
{

  @Test
  void newlyCreatedContainerDoesNotAllocateMapOrList() throws Exception
  {
    NodeChildren children = new NodeChildren();

    assertNoCollectionFields(children);
  }

  @Test
  void singleChildLookupDoesNotAllocateNameMap() throws Exception
  {
    NodeChildren children = new NodeChildren();
    INode node = createNode("OnlyChild");
    children.add(node);

    assertSame(node, children.find("OnlyChild"));
    assertSame(node, children.find(node.getProperty().getDescription()));
    assertEquals(0, children.indexOf(node.getProperty().getDescription()));

    assertNoCollectionFields(children);
  }

  @Test
  void repeatedLookupsUseCompactIndexInsteadOfCollections() throws Exception
  {
    NodeChildren children = new NodeChildren();
    List<INode> nodes = new ArrayList<>();
    for (int i = 0; i < 5; i++)
    {
      INode node = createNode("Child" + i);
      nodes.add(node);
      children.add(node);
    }

    // first lookup still uses linear scan, second builds the compact index
    for (int i = 0; i < 5; i++)
      assertSame(nodes.get(i), children.find("Child" + i));
    for (int i = 4; i >= 0; i--)
      assertSame(nodes.get(i), children.find("Child" + i));
    assertNull(children.find("Missing"));

    assertNoCollectionFields(children);
  }

  @Test
  void addingManyChildrenBuildsCompactIndexWithoutRepeatedLinearScans() throws Exception
  {
    NodeChildren children = new NodeChildren();
    List<INode> nodes = new ArrayList<>();
    for (int i = 0; i < 32; i++)
    {
      INode node = createNode("AddedChild" + i);
      nodes.add(node);
      children.add(node);
    }

    assertTrue(readAuxiliary(children) instanceof Object[],
               "explicit add() must trigger the compact name index like repeated lookup");
    for (int i = 0; i < nodes.size(); i++)
      assertSame(nodes.get(i), children.find("AddedChild" + i));

    assertNoCollectionFields(children);
  }

  @Test
  void removeAndRenameOnSmallContainerDoNotBuildIndexArray() throws Exception
  {
    NodeChildren children = new NodeChildren();
    INode first = createNode("First");
    INode second = createNode("Second");
    children.add(first);
    children.add(second);

    assertTrue(children.remove(first));
    assertFalse(readAuxiliary(children) instanceof Object[],
                "remove() on a small container must not allocate the index array");

    children.rename(second.getProperty().getDescription(), "Renamed");
    assertFalse(readAuxiliary(children) instanceof Object[],
                "rename() on a small container must not allocate the index array");
    assertSame(second, children.find("Renamed"));
    assertNull(children.find("Second"));
  }

  @Test
  void removingForeignNodeWithExistingNameOnSmallContainerKeepsMappingSemanticsWithoutIndex() throws Exception
  {
    NodeChildren children = new NodeChildren();
    INode original = createNode("Original");
    children.add(original);

    INode foreign = createNode("Original");
    assertTrue(children.remove(foreign));
    assertFalse(readAuxiliary(children) instanceof Object[],
                "foreign removal on a small container must not allocate the index array");
    assertEquals(1, children.asList().size());
    assertNull(children.find("Original"));

    INode replacement = createNode("Original");
    children.add(replacement);
    assertSame(replacement, children.find("Original"));
    assertFalse(readAuxiliary(children) instanceof Object[],
                "reusing a dropped name on a small container must not allocate the index array");
  }

  private static Object readAuxiliary(NodeChildren pChildren) throws Exception
  {
    Field field = NodeChildren.class.getDeclaredField("auxiliary");
    field.setAccessible(true);
    return field.get(pChildren);
  }

  private static void assertNoCollectionFields(NodeChildren pChildren) throws Exception
  {
    List<Object> pending = new ArrayList<>();
    pending.add(pChildren);
    for (int depth = 0; depth < 2 && !pending.isEmpty(); depth++)
    {
      List<Object> next = new ArrayList<>();
      for (Object current : pending)
      {
        if (current == null || current instanceof INode)
          continue;
        for (Class<?> type = current.getClass(); type != null && type != Object.class; type = type.getSuperclass())
        {
          for (Field field : type.getDeclaredFields())
          {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive())
              continue;
            field.setAccessible(true);
            Object value = field.get(current);
            assertFalse(value instanceof Map, () -> "unexpected eager/lazy map in " + field);
            assertFalse(value instanceof List, () -> "unexpected eager/lazy list in " + field);
            assertFalse(value instanceof Collection, () -> "unexpected eager/lazy collection in " + field);
            if (value != null && !value.getClass().isArray() &&
                value.getClass().getName().startsWith("de.adito.propertly"))
              next.add(value);
          }
        }
      }
      pending = next;
    }
  }

  @NotNull
  private static INode createNode(@NotNull String pName)
  {
    Hierarchy<ColoredPitProvider> hierarchy = new Hierarchy<>(pName, new ColoredPitProvider());
    return new Node(hierarchy, null, hierarchy.getProperty().getDescription(), false);
  }
}
