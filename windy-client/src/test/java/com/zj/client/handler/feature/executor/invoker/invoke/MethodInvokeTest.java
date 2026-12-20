package com.zj.client.handler.feature.executor.invoker.invoke;

import com.zj.client.handler.feature.ability.wait.WaitInvoker;
import com.zj.client.handler.feature.executor.invoker.loader.PluginManager;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.IAsyncNotifyListener;
import com.zj.plugin.loader.ParameterDefine;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 反射方法缓存的回归：缓存只能加速查找，不能改变方法匹配结果；插件重载后必须丢弃旧缓存。
 *
 * @author guyuelan
 */
public class MethodInvokeTest {

  @Test
  void repeatedInvokeShouldHitMethodCache() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    Object first = methodInvoke.invoke(unit("echo"), new FeatureExecuteContext());
    Object second = methodInvoke.invoke(unit("echo"), new FeatureExecuteContext());

    assertEquals("none:1", first);
    assertEquals("none:2", second, "第二次调用应复用同一个执行实例");
    assertEquals(1, methodCacheSize(methodInvoke), "重复调用同一个方法不应继续往缓存里加条目");
  }

  @Test
  void overloadedMethodShouldMatchByArgumentTypes() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    assertEquals("one:a", methodInvoke.invoke(unit("echo", "a"), new FeatureExecuteContext()));
    assertEquals("two:a,b", methodInvoke.invoke(unit("echo", "a", "b"), new FeatureExecuteContext()));
    assertEquals(2, methodCacheSize(methodInvoke), "不同参数类型的重载方法必须各自缓存");

    //值为null的参数没有运行时类型，匹配口径要与 MethodUtils.invokeMethod 保持一致
    assertEquals("two:a,null", methodInvoke.invoke(unit("echo", "a", null), new FeatureExecuteContext()));
  }

  @Test
  void bindListenerShouldAlsoBeCached() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    methodInvoke.invoke(unit("echo"), new FeatureExecuteContext(), () -> {
    });

    assertEquals(2, methodCacheSize(methodInvoke), "bindListener 与业务方法应共用同一张方法缓存");
  }

  @Test
  void missingMethodShouldReturnFailedDetail() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    Object result = methodInvoke.invoke(unit("missing"), new FeatureExecuteContext());

    assertTrue(result instanceof ExecuteDetailVo, "方法不存在时应返回失败结果而不是抛出异常");
    ExecuteDetailVo detail = (ExecuteDetailVo) result;
    assertFalse(detail.getResponseDetailVo().getResponseStatus());
    String errorMessage = detail.getResponseDetailVo().getErrorMessage();
    assertTrue(errorMessage.contains("No such accessible method: missing()"),
        "错误信息应保留原 MethodUtils 的口径，实际=" + errorMessage);
  }

  @Test
  void targetExceptionShouldBeUnwrappedInErrorMessage() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    Object result = methodInvoke.invoke(unit("fail", "boom"), new FeatureExecuteContext());

    assertTrue(result instanceof ExecuteDetailVo);
    ExecuteDetailVo detail = (ExecuteDetailVo) result;
    assertFalse(detail.responseStatus());
    String errorMessage = detail.getResponseDetailVo().getErrorMessage();
    assertTrue(errorMessage.contains("java.lang.IllegalStateException: boom"),
        "错误信息应展示目标方法的真实异常，实际=" + errorMessage);
    assertFalse(errorMessage.contains("InvocationTargetException"),
        "不应把反射包装异常当作根因展示");
  }

  @Test
  void typedLongParamShouldAcceptStringAndIntegerValues() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    assertEquals("long:10", methodInvoke.invoke(
        typedUnit("echoLong", "timeout", "Long", "10"), new FeatureExecuteContext()));
    assertEquals("long:10", methodInvoke.invoke(
        typedUnit("echoLong", "timeout", "Long", 10), new FeatureExecuteContext()));
  }

  @Test
  void blankWaitTimeoutShouldReportParamErrorInsteadOfNoSuchMethod() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();
    ExecutorUnit executorUnit = typedUnit("waitTimeout", "timeout", "Long", "");
    executorUnit.setService(WaitInvoker.class.getName());

    Object result = methodInvoke.invoke(executorUnit, new FeatureExecuteContext());

    assertTrue(result instanceof ExecuteDetailVo);
    ExecuteDetailVo detail = (ExecuteDetailVo) result;
    assertFalse(detail.getResponseDetailVo().getResponseStatus());
    String errorMessage = detail.getResponseDetailVo().getErrorMessage();
    assertTrue(errorMessage.contains("参数[timeout]不能为空"),
        "空等待时长应提示参数为空，实际=" + errorMessage);
    assertFalse(errorMessage.contains("NoSuchMethodException"),
        "不应再暴露反射方法找不到的底层错误，实际=" + errorMessage);
  }

  @Test
  void invalidTypedParamShouldReportConvertError() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();

    Object result = methodInvoke.invoke(
        typedUnit("echoLong", "timeout", "Long", "abc"), new FeatureExecuteContext());

    assertTrue(result instanceof ExecuteDetailVo);
    ExecuteDetailVo detail = (ExecuteDetailVo) result;
    assertFalse(detail.getResponseDetailVo().getResponseStatus());
    String errorMessage = detail.getResponseDetailVo().getErrorMessage();
    assertTrue(errorMessage.contains("参数[timeout]的值[abc]无法转换为Long类型"),
        "非法参数值应提示类型转换失败，实际=" + errorMessage);
  }

  @Test
  void reloadPluginShouldDropMethodCache() throws Exception {
    MethodInvoke methodInvoke = newMethodInvoke();
    methodInvoke.invoke(unit("echo"), new FeatureExecuteContext());
    assertEquals(1, methodCacheSize(methodInvoke));

    assertTrue(methodInvoke.loadPluginFromDisk());

    //Method 强引用着上一轮插件的 Class，不换表整个插件 ClassLoader 都无法回收
    assertEquals(0, methodCacheSize(methodInvoke), "插件重载后必须丢弃旧方法缓存");
  }

  /**
   * 构造器会异步加载一次插件，这里等它跑完再串行跑一次，保证缓存起点可控
   * */
  private static MethodInvoke newMethodInvoke() throws Exception {
    CountDownLatch loaded = new CountDownLatch(1);
    PluginManager pluginManager = new PluginManager(null) {
      @Override
      public synchronized List<Feature> loadPlugins() {
        try {
          return Collections.emptyList();
        } finally {
          loaded.countDown();
        }
      }
    };
    MethodInvoke methodInvoke = new MethodInvoke(pluginManager);
    assertTrue(loaded.await(5, TimeUnit.SECONDS), "插件加载线程未在预期时间内启动");
    methodInvoke.loadPluginFromDisk();
    return methodInvoke;
  }

  private static ExecutorUnit unit(String method, Object... values) {
    ExecutorUnit executorUnit = new ExecutorUnit();
    executorUnit.setService(EchoTarget.class.getName());
    executorUnit.setMethod(method);
    if (values.length > 0) {
      List<ParameterDefine> params = new ArrayList<>();
      for (Object value : values) {
        ParameterDefine paramDefine = new ParameterDefine();
        paramDefine.setParamKey("arg" + params.size());
        paramDefine.setValue(value);
        params.add(paramDefine);
      }
      executorUnit.setParams(params);
    }
    return executorUnit;
  }

  private static ExecutorUnit typedUnit(String method, String key, String type, Object value) {
    ExecutorUnit executorUnit = new ExecutorUnit();
    executorUnit.setService(EchoTarget.class.getName());
    executorUnit.setMethod(method);
    ParameterDefine paramDefine = new ParameterDefine();
    paramDefine.setParamKey(key);
    paramDefine.setType(type);
    paramDefine.setValue(value);
    executorUnit.setParams(new ArrayList<>(Collections.singletonList(paramDefine)));
    return executorUnit;
  }

  private static int methodCacheSize(MethodInvoke methodInvoke) throws Exception {
    Field field = MethodInvoke.class.getDeclaredField("methodCache");
    field.setAccessible(true);
    return ((Map<?, ?>) field.get(methodInvoke)).size();
  }

  /**
   * 模拟插件执行类：无参、单参、双参三个重载，以及 bindListener
   * */
  public static class EchoTarget implements Feature {

    private final List<String> calls = new ArrayList<>();

    public String echo() {
      calls.add("none");
      return "none:" + calls.size();
    }

    public String echo(String value) {
      calls.add("one");
      return "one:" + value;
    }

    public String echo(String value, String other) {
      calls.add("two");
      return "two:" + value + "," + other;
    }

    public String echoLong(Long timeout) {
      return "long:" + timeout;
    }

    public String fail(String message) {
      throw new IllegalStateException(message);
    }

    @Override
    public void bindListener(IAsyncNotifyListener listener) {
      calls.add("bind");
    }

    @Override
    public List<FeatureDefine> scanFeatureDefines() {
      return Collections.emptyList();
    }
  }
}
