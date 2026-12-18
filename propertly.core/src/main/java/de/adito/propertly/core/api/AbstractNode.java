package de.adito.propertly.core.api;

import de.adito.propertly.core.common.PropertlyUtility;
import de.adito.propertly.core.common.path.PropertyPath;
import de.adito.propertly.core.spi.*;
import de.adito.util.weak.MixedReferences;
import org.jetbrains.annotations.*;

import java.util.*;
import java.util.function.Consumer;

/**
 * Abstract class for INode implementations.
 *
 * @author PaL
 * Date: 09.02.13
 * Time: 19:36
 */
public abstract class AbstractNode implements INode
{

  private Hierarchy hierarchy;
  private AbstractNode parent;
  private HierarchyProperty property;

  private _MixedReferences listeners;


  protected AbstractNode(@NotNull Hierarchy pHierarchy, @Nullable AbstractNode pParent,
                         @NotNull IPropertyDescription pPropertyDescription, boolean pDynamic)
  {
    hierarchy = pHierarchy;
    parent = pParent;
    if (pDynamic || parent == null)
      property = new DynamicHierarchyProperty(this, pPropertyDescription);
    else
      property = new HierarchyProperty(this, pPropertyDescription);
  }

  @NotNull
  @Override
  public Hierarchy getHierarchy()
  {
    if (hierarchy == null)
      throw new NullPointerException("node is invalid");
    return hierarchy;
  }

  @Nullable
  @Override
  public AbstractNode getParent()
  {
    return parent;
  }

  @NotNull
  @Override
  public IProperty getProperty()
  {
    if (property == null)
      throw new NullPointerException("node is invalid");
    return property;
  }

  @Override
  public boolean isValid()
  {
    return hierarchy != null;
  }

  @Override
  public synchronized void remove()
  {
    hierarchy = null;
    parent = null;
    property = null;
    if (listeners != null)
    {
      listeners.clear();
      listeners.propertyListeners = null;
    }
    listeners = null;
  }

  protected synchronized void clearListeners()
  {
    if (listeners != null)
      listeners.clear();
  }

  @Override
  public synchronized void addWeakListener(@NotNull IPropertyPitEventListener pListener)
  {
    ensureValid();
    if (listeners == null)
      listeners = new _MixedReferences();
    listeners.addWeak(pListener);
  }

  @Override
  public synchronized void addStrongListener(@NotNull IPropertyPitEventListener pListener)
  {
    ensureValid();
    if (listeners == null)
      listeners = new _MixedReferences();
    listeners.addStrong(pListener);
  }

  @Override
  public synchronized void removeListener(@NotNull IPropertyPitEventListener pListener)
  {
    ensureValid();
    if (listeners != null)
      listeners.remove(pListener);
  }

  synchronized void addWeakPropertyListener(@NotNull IPropertyEventListener pListener)
  {
    if (listeners == null)
      listeners = new _MixedReferences();
    if (listeners.propertyListeners == null)
      listeners.propertyListeners = new MixedReferences<>();
    listeners.propertyListeners.addWeak(pListener);
  }

  synchronized void addStrongPropertyListener(@NotNull IPropertyEventListener pListener)
  {
    if (listeners == null)
      listeners = new _MixedReferences();
    if (listeners.propertyListeners == null)
      listeners.propertyListeners = new MixedReferences<>();
    listeners.propertyListeners.addStrong(pListener);
  }

  synchronized void removePropertyListener(@NotNull IPropertyEventListener pListener)
  {
    if (listeners != null && listeners.propertyListeners != null)
      listeners.propertyListeners.remove(pListener);
  }

  private MixedReferences<IPropertyEventListener> getPropertyListeners()
  {
    synchronized (this)
    {
      return listeners == null ? null : listeners.propertyListeners;
    }
  }

  void firePropertyValueWillBeChanged(@NotNull IProperty pProperty, @Nullable Object pOldValue, @Nullable Object pNewValue,
                                      @NotNull Consumer<Runnable> pOnRemoved, @NotNull Set<Object> pAttributes)
  {
    MixedReferences<IPropertyEventListener> localListeners = getPropertyListeners();
    if (localListeners == null)
      return;
    for (IPropertyEventListener listener : localListeners)
      //noinspection unchecked
      listener.propertyValueWillBeChanged(pProperty, pOldValue, pNewValue, pOnRemoved, pAttributes);
  }

  void firePropertyValueChanged(@NotNull IProperty pProperty, @Nullable Object pOldValue, @Nullable Object pNewValue,
                                @NotNull Set<Object> pAttributes)
  {
    MixedReferences<IPropertyEventListener> localListeners = getPropertyListeners();
    if (localListeners == null)
      return;
    for (IPropertyEventListener listener : localListeners)
      //noinspection unchecked
      listener.propertyValueChanged(pProperty, pOldValue, pNewValue, pAttributes);
  }

  void firePropertyNameChanged(@NotNull IProperty pProperty, @NotNull String pOldName, @NotNull String pNewName,
                               @NotNull Set<Object> pAttributes)
  {
    MixedReferences<IPropertyEventListener> localListeners = getPropertyListeners();
    if (localListeners == null)
      return;
    for (IPropertyEventListener listener : localListeners)
      //noinspection unchecked
      listener.propertyNameChanged(pProperty, pOldName, pNewName, pAttributes);
  }

  void firePropertyWillBeRemoved(@NotNull IProperty pProperty, @NotNull Consumer<Runnable> pOnRemoved,
                                 @NotNull Set<Object> pAttributes)
  {
    MixedReferences<IPropertyEventListener> localListeners = getPropertyListeners();
    if (localListeners == null)
      return;
    for (IPropertyEventListener listener : localListeners)
      //noinspection unchecked
      listener.propertyWillBeRemoved(pProperty, pOnRemoved, pAttributes);
  }

  protected void fireValueWillBeChange(@Nullable Object pOldValue, @Nullable Object pNewValue, @NotNull Consumer<Runnable> pOnRemoved,
                                       @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    HierarchyProperty localProperty = (HierarchyProperty) getProperty();
    getHierarchy().fireValueWillBeChanged(localProperty, pOldValue, pNewValue, pOnRemoved, pAttributes);
    AbstractNode localParent = getParent();
    if (localParent != null)
    {
      if (localParent.listeners != null)
      {
        List<IPropertyPitEventListener> parentalListeners = localParent.listeners.getObjects();
        for (IPropertyPitEventListener eventListener : parentalListeners)
          //noinspection unchecked
          eventListener.propertyValueWillBeChanged(localProperty, pOldValue, pNewValue, pOnRemoved, pAttributes);
      }
    }
    localProperty.fireValueWillBeChanged(pOldValue, pNewValue, pOnRemoved, pAttributes);
  }

  protected void fireValueChange(@Nullable Object pOldValue, @Nullable Object pNewValue, @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    HierarchyProperty localProperty = (HierarchyProperty) getProperty();
    getHierarchy().fireValueChanged(localProperty, pOldValue, pNewValue, pAttributes);
    AbstractNode localParent = getParent();
    if (localParent != null)
    {
      if (localParent.listeners != null)
      {
        List<IPropertyPitEventListener> parentalListeners = localParent.listeners.getObjects();
        for (IPropertyPitEventListener eventListener : parentalListeners)
          //noinspection unchecked
          eventListener.propertyValueChanged(localProperty, pOldValue, pNewValue, pAttributes);
      }
    }
    localProperty.fireValueChanged(pOldValue, pNewValue, pAttributes);
  }

  protected void fireNodeAdded(@NotNull IPropertyDescription pPropertyDescription, @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    IPropertyPitProvider ppp = (IPropertyPitProvider) getValue();
    getHierarchy().firePropertyAdded(ppp, pPropertyDescription, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyAdded(ppp, pPropertyDescription, pAttributes);
    }
  }

  protected void fireNodeWillBeRemoved(@NotNull IPropertyDescription pPropertyDescription, @NotNull Consumer<Runnable> pOnRemoved,
                                       @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    IPropertyPitProvider ppp = (IPropertyPitProvider) getValue();
    HierarchyProperty property = (HierarchyProperty) ppp.getPit().getProperty(pPropertyDescription);
    getHierarchy().firePropertyWillBeRemoved(property, pOnRemoved, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyWillBeRemoved(property, pOnRemoved, pAttributes);
    }
    property.fireWillBeRemoved(pOnRemoved, pAttributes);
  }

  protected void fireNodeRemoved(@NotNull IPropertyDescription pPropertyDescription, @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    IPropertyPitProvider ppp = (IPropertyPitProvider) getValue();
    getHierarchy().firePropertyRemoved(ppp, pPropertyDescription, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyRemoved(ppp, pPropertyDescription, pAttributes);
    }
  }

  protected void firePropertyOrderWillBeChanged(@NotNull Consumer<Runnable> pOnRemoved, @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    IPropertyPitProvider ppp = (IPropertyPitProvider) getValue();
    getHierarchy().fireChildrenOrderWillBeChanged(ppp, pOnRemoved, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyOrderWillBeChanged(ppp, pOnRemoved, pAttributes);
    }
  }

  protected void firePropertyOrderChanged(@NotNull Set<Object> pAttributes)
  {
    ensureValid();
    IPropertyPitProvider ppp = (IPropertyPitProvider) getValue();
    getHierarchy().fireChildrenOrderChanged(ppp, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyOrderChanged(ppp, pAttributes);
    }
  }

  protected void firePropertyNameChanged(@NotNull String pOldName, @NotNull String pNewName, @NotNull Set<Object> pAttributes)
  {
    ensureValid();
    HierarchyProperty localProperty = (HierarchyProperty) getProperty();
    getHierarchy().firePropertyRenamed(localProperty, pOldName, pNewName, pAttributes);
    if (listeners != null)
    {
      List<IPropertyPitEventListener> localListeners = listeners.getObjects();
      for (IPropertyPitEventListener listener : localListeners)
        //noinspection unchecked
        listener.propertyNameChanged(localProperty, pOldName, pNewName, pAttributes);
    }
    localProperty.fireNameChanged(pOldName, pNewName, pAttributes);
  }

  @Override
  public String toString()
  {
    if (isValid())
      return PropertlyUtility.asString(this, "path=" + new PropertyPath(getProperty()), "value=" + getProperty().getValue());
    return PropertlyUtility.asString(this, "invalid");
  }

  protected void ensureValid()
  {
    if (!isValid())
      throw new NullPointerException("node is invalid.");
  }

  /**
   * {@link MixedReferences}-implementation with direct access to a copy of the stored objects.
   */
  private static class _MixedReferences extends MixedReferences<IPropertyPitEventListener>
  {
    private MixedReferences<IPropertyEventListener> propertyListeners;

    @NotNull
    @Override
    public List<IPropertyPitEventListener> getObjects()
    {
      return super.getObjects();
    }
  }

}
