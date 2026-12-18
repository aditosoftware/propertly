package de.adito.propertly.core.api;

import de.adito.propertly.test.core.impl.*;
import org.junit.jupiter.api.*;

import java.lang.reflect.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies which children storage implementation is used for static and mutable
 * property pit providers.
 */
class NodeChildrenStorageTest
{

  @Test
  void staticProviderUsesCompactArrayBackedChildren() throws Exception
  {
    Hierarchy<ColoredPitProvider> hierarchy = new Hierarchy<>("root", new ColoredPitProvider());

    Object children = readChildrenField(hierarchy.getNode());

    assertNotNull(children);
    assertEquals(NodeChildren.class, children.getClass(),
                 "static providers must use the array-backed children storage");
    assertTrue(((NodeChildren) children).isStaticMode(),
               "static providers must use the shared static layout mode");
  }

  @Test
  void mutableProviderStillUsesDynamicNodeChildren() throws Exception
  {
    Hierarchy<DynamicTestPropertyPitProvider> hierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());

    Object children = readChildrenField(hierarchy.getNode());

    assertEquals(NodeChildren.class, children.getClass(),
                 "mutable providers must keep using NodeChildren");
    assertFalse(((NodeChildren) children).isStaticMode(),
                "mutable providers must use dynamic storage mode");
  }

  private static Object readChildrenField(INode pNode) throws Exception
  {
    Field field = Node.class.getDeclaredField("children");
    field.setAccessible(true);
    return field.get(pNode);
  }
}
