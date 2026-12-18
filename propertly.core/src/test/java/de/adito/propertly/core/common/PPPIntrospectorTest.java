package de.adito.propertly.core.common;

import de.adito.propertly.core.common.exception.*;
import de.adito.propertly.core.spi.*;
import de.adito.propertly.core.spi.extension.AbstractPPP;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

public class PPPIntrospectorTest
{

  @Test
  public void testWrongModifier()
  {
    assertThrows(WrongModifiersException.class, () -> {
      PPPIntrospector.get(WRONG_MODIFIER_PIT.class);
    });
  }

  private static class WRONG_MODIFIER_PIT extends AbstractPPP<IPropertyPitProvider, WRONG_MODIFIER_PIT, Object>
  {
    IPropertyDescription<WRONG_MODIFIER_PIT, String> PROPERTY = PD.create(WRONG_MODIFIER_PIT.class);
  }

  @Test
  public void testWrongInit() throws Throwable
  {
    assertThrows(InitializationException.class, () -> {
      try
      {
        PPPIntrospector.get(WRONG_INIT_PIT.class);
      }
      catch (ExceptionInInitializerError e)
      {
        throw e.getException();
      }
    });
  }

  private static class WRONG_INIT_PIT extends AbstractPPP<IPropertyPitProvider, WRONG_MODIFIER_PIT, Object>
  {
    public static final IPropertyDescription<WRONG_MODIFIER_PIT, String> PROPERTY = createFailingProperty();

    private static IPropertyDescription<WRONG_MODIFIER_PIT, String> createFailingProperty()
    {
      throw new InitializationException("intentional initialization failure");
    }
  }

  @Test
  public void testProperInit()
  {
    PPPIntrospector.get(PROPER_PIT.class);
  }

  @Test
  public void concurrentIntrospectionReturnsSameCachedValues() throws Exception
  {
    ExecutorService executor = Executors.newFixedThreadPool(8);
    try
    {
      List<Future<Set<IPropertyDescription>>> pendingSets = new ArrayList<>();
      List<Future<Class<?>>> pendingChildTypes = new ArrayList<>();
      for (int i = 0; i < 8; i++)
      {
        pendingSets.add(executor.submit(() -> PPPIntrospector.get(CONCURRENT_PIT.class)));
        pendingChildTypes.add(executor.submit(() -> PPPIntrospector.getChildType(CONCURRENT_PIT.class)));
      }
      Set<IPropertyDescription> expected = pendingSets.get(0).get();
      assertEquals(1, expected.size());
      for (Future<Set<IPropertyDescription>> pending : pendingSets)
        assertSame(expected, pending.get());
      Class<?> expectedChildType = pendingChildTypes.get(0).get();
      assertEquals(Object.class, expectedChildType);
      for (Future<Class<?>> pending : pendingChildTypes)
        assertSame(expectedChildType, pending.get());
    }
    finally
    {
      executor.shutdownNow();
    }
  }

  private static class PROPER_PIT extends AbstractPPP<IPropertyPitProvider, PROPER_PIT, Object>
  {
    public static final IPropertyDescription<PROPER_PIT, String> PROPERTY = PD.create(PROPER_PIT.class);
  }

  private static class CONCURRENT_PIT extends AbstractPPP<IPropertyPitProvider, CONCURRENT_PIT, Object>
  {
    public static final IPropertyDescription<CONCURRENT_PIT, String> PROPERTY = PD.create(CONCURRENT_PIT.class);
  }

}