package de.adito.propertly.core.api;

import de.adito.propertly.core.common.PropertyEventAdapter;
import de.adito.propertly.core.spi.*;
import de.adito.propertly.test.core.impl.DynamicTestPropertyPitProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for property listeners stored on the owning node.
 */
class PropertyListenerStorageTest
{

  @Test
  void strongListenerReceivesAllPropertyEventsAndCanBeRemoved()
  {
    Hierarchy<DynamicTestPropertyPitProvider> hierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());
    IProperty<DynamicTestPropertyPitProvider, Color> property =
        hierarchy.getValue().getPit().addProperty("dynamicColor", Color.BLUE);
    List<String> events = new ArrayList<>();
    PropertyEventAdapter<DynamicTestPropertyPitProvider, Color> listener = recordingListener(events);

    property.addStrongListener(listener);
    property.setValue(Color.RED);
    property.rename("renamedColor");
    assertTrue(hierarchy.getValue().getPit().removeProperty((IPropertyDescription) property.getDescription()));

    assertEquals(Arrays.asList(
        "will:java.awt.Color[r=0,g=0,b=255]:java.awt.Color[r=255,g=0,b=0]",
        "changed:java.awt.Color[r=0,g=0,b=255]:java.awt.Color[r=255,g=0,b=0]",
        "onChanged",
        "name:dynamicColor:renamedColor",
        "willRemove",
        "onRemoved"
    ), events);

    Hierarchy<DynamicTestPropertyPitProvider> secondHierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());
    IProperty<DynamicTestPropertyPitProvider, Color> secondProperty =
        secondHierarchy.getValue().getPit().addProperty("color", Color.BLUE);
    List<String> secondEvents = new ArrayList<>();
    PropertyEventAdapter<DynamicTestPropertyPitProvider, Color> secondListener = recordingListener(secondEvents);
    secondProperty.addStrongListener(secondListener);
    secondProperty.removeListener(secondListener);
    secondProperty.setValue(Color.RED);
    assertTrue(secondEvents.isEmpty(), "removed listener must not receive events");
  }

  @Test
  void weakListenerReceivesEventsWhileAliveAndCanBeRemoved()
  {
    Hierarchy<DynamicTestPropertyPitProvider> hierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());
    IProperty<DynamicTestPropertyPitProvider, Color> property =
        hierarchy.getValue().getPit().addProperty("dynamicColor", Color.BLUE);
    List<String> events = new ArrayList<>();
    PropertyEventAdapter<DynamicTestPropertyPitProvider, Color> listener = recordingListener(events);

    property.addWeakListener(listener);
    property.setValue(Color.RED);
    assertEquals(3, events.size(), "weak listener must receive value events while alive");

    property.removeListener(listener);
    events.clear();
    property.setValue(Color.GREEN);
    assertTrue(events.isEmpty(), "removed weak listener must not receive events");
  }

  @Test
  void clearListenersKeepsPropertyListeners()
  {
    Hierarchy<DynamicTestPropertyPitProvider> hierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());
    IProperty<IPropertyPitProvider, DynamicTestPropertyPitProvider> rootProperty =
        (IProperty) hierarchy.getProperty();
    List<String> events = new ArrayList<>();
    IPropertyEventListener<IPropertyPitProvider, DynamicTestPropertyPitProvider> listener =
        new PropertyEventAdapter<IPropertyPitProvider, DynamicTestPropertyPitProvider>()
        {
          @Override
          public void propertyValueChanged(@NotNull IProperty<IPropertyPitProvider, DynamicTestPropertyPitProvider> pProperty,
                                           DynamicTestPropertyPitProvider pOldValue,
                                           DynamicTestPropertyPitProvider pNewValue, @NotNull Set<Object> pAttributes)
          {
            events.add("changed");
          }
        };
    rootProperty.addStrongListener(listener);

    rootProperty.setValue(new DynamicTestPropertyPitProvider());
    assertEquals(Collections.singletonList("changed"), events,
                 "node clearListeners() must not clear property listeners");
  }

  @Test
  void removeClearsListenerStorageButHeldPropertyCanStillManageListeners()
  {
    Hierarchy<DynamicTestPropertyPitProvider> hierarchy =
        new Hierarchy<>("root", new DynamicTestPropertyPitProvider());
    IProperty<DynamicTestPropertyPitProvider, Color> property =
        hierarchy.getValue().getPit().addProperty("dynamicColor", Color.BLUE);
    IPropertyEventListener<DynamicTestPropertyPitProvider, Color> listener = recordingListener(new ArrayList<>());
    property.addStrongListener(listener);
    AbstractNode node = ((HierarchyProperty) property).getNode();

    assertTrue(hierarchy.getValue().getPit().removeProperty((IPropertyDescription) property.getDescription()));

    assertFalse(property.isValid());
    assertNull(readListenersField(node),
               "removed nodes must not retain property listener graphs");
    assertDoesNotThrow(() -> {
      property.addStrongListener(listener);
      property.removeListener(listener);
    });
  }

  private static <S extends IPropertyPitProvider, T> PropertyEventAdapter<S, T> recordingListener(List<String> pEvents)
  {
    return new PropertyEventAdapter<S, T>()
    {
      @Override
      public void propertyValueWillBeChanged(@NotNull IProperty<S, T> pProperty, T pOldValue, T pNewValue,
                                             @NotNull Consumer<Runnable> pOnChanged, @NotNull Set<Object> pAttributes)
      {
        pEvents.add("will:" + pOldValue + ":" + pNewValue);
        pOnChanged.accept(() -> pEvents.add("onChanged"));
      }

      @Override
      public void propertyValueChanged(@NotNull IProperty<S, T> pProperty, T pOldValue, T pNewValue,
                                       @NotNull Set<Object> pAttributes)
      {
        pEvents.add("changed:" + pOldValue + ":" + pNewValue);
      }

      @Override
      public void propertyNameChanged(@NotNull IProperty<S, T> pProperty, @NotNull String pOldName,
                                      @NotNull String pNewName, @NotNull Set<Object> pAttributes)
      {
        pEvents.add("name:" + pOldName + ":" + pNewName);
      }

      @Override
      public void propertyWillBeRemoved(@NotNull IProperty<S, T> pProperty, @NotNull Consumer<Runnable> pOnRemoved,
                                        @NotNull Set<Object> pAttributes)
      {
        pEvents.add("willRemove");
        pOnRemoved.accept(() -> pEvents.add("onRemoved"));
      }
    };
  }

  private static Object readListenersField(AbstractNode pNode)
  {
    try
    {
      Field field = AbstractNode.class.getDeclaredField("listeners");
      field.setAccessible(true);
      return field.get(pNode);
    }
    catch (ReflectiveOperationException e)
    {
      throw new AssertionError(e);
    }
  }
}
