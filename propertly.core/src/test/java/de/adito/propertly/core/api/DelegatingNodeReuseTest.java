package de.adito.propertly.core.api;

import de.adito.propertly.core.common.PD;
import de.adito.propertly.core.common.path.PropertyPath;
import de.adito.propertly.core.spi.*;
import de.adito.propertly.core.spi.extension.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Ensures that delegating nodes keep their child storage across delegate syncs
 * instead of allocating a new container on every alignment.
 */
class DelegatingNodeReuseTest
{
  @Test
  void alignToDelegateReusesExistingChildrenContainer() throws Exception
  {
    Hierarchy<DummyModel> source = new Hierarchy<>("source", new DummyModel());
    Hierarchy<DummyModel> delegating = new DelegatingHierarchy<DummyModel>(source)
    {
    };

    INode sourceNode = readNode(source);
    INode delegatingNode = readNode(delegating);
    Object containerBefore = readChildren(delegatingNode);
    assertNotNull(containerBefore);

    // trigger another alignment without replacing the value class
    delegating.getValue().setValue(DummyModel.subModels, new SubModelContainer());
    Object containerAfter = readChildren(delegatingNode);
    assertSame(containerBefore, containerAfter,
               "alignToDelegate must reuse the existing children container");

    // applying a value change on the static child property triggers sync as well
    delegating.getValue().setValue(DummyModel.staticSubModel, new SubModel());
    assertSame(containerBefore, readChildren(delegatingNode),
               "syncs must not recreate an already existing children container");

    // sanity: source and delegate are still wired
    assertNotNull(new PropertyPath(delegating.getValue()).find(delegating));
    assertNotNull(sourceNode);
  }

  @Test
  void alignToDelegateKeepsChildIdentityAcrossNoOpSync() throws Exception
  {
    Hierarchy<DummyModel> source = new Hierarchy<>("source", new DummyModel());
    Hierarchy<DummyModel> delegating = new DelegatingHierarchy<DummyModel>(source)
    {
    };

    INode delegatingNode = readNode(delegating);
    INode childBefore = delegatingNode.findNode(DummyModel.simpleStringProperty.getName());
    assertNotNull(childBefore);

    delegating.getValue().setValue(DummyModel.simpleStringProperty, "changed");

    assertSame(childBefore, delegatingNode.findNode(DummyModel.simpleStringProperty.getName()),
               "existing child nodes should be reused when their description is unchanged");
  }

  private static INode readNode(Hierarchy<?> pHierarchy) throws Exception
  {
    return (INode) Hierarchy.class.getDeclaredMethod("getNode").invoke(pHierarchy);
  }

  private static Object readChildren(INode pNode) throws Exception
  {
    Class<?> nodeClass = pNode.getClass();
    while (nodeClass != null && nodeClass != Object.class)
    {
      try
      {
        Field childrenField = nodeClass.getDeclaredField("children");
        childrenField.setAccessible(true);
        return childrenField.get(pNode);
      }
      catch (NoSuchFieldException ignored)
      {
        nodeClass = nodeClass.getSuperclass();
      }
    }
    fail("no children field found at " + pNode.getClass());
    return null;
  }

  public static class DummyModel extends AbstractPPP<IPropertyPitProvider<?, ?, ?>, DummyModel, Object>
  {
    public static final IPropertyDescription<DummyModel, String> simpleStringProperty = PD.create(DummyModel.class);
    public static final IPropertyDescription<DummyModel, SubModel> staticSubModel = PD.create(DummyModel.class);
    public static final IPropertyDescription<DummyModel, SubModelContainer> subModels = PD.create(DummyModel.class);
  }

  public static class SubModelContainer extends AbstractMutablePPP<IPropertyPitProvider<?, ?, ?>, SubModelContainer, Object>
  {
    public SubModelContainer()
    {
      super(Object.class);
    }
  }

  public static class SubModel extends AbstractPPP<IPropertyPitProvider<?, ?, ?>, SubModel, Object>
  {
  }
}
