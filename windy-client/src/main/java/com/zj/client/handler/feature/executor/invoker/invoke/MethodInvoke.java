package com.zj.client.handler.feature.executor.invoker.invoke;

import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.invoker.loader.PluginManager;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.client.utils.ExceptionUtils;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.support.ParamValueCaster;
import com.zj.common.enums.InvokerType;
import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.IAsyncNotifyListener;
import com.zj.plugin.loader.ParamValueType;
import com.zj.plugin.loader.ParameterDefine;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ClassUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.reflect.ConstructorUtils;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.springframework.stereotype.Component;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class MethodInvoke implements IExecuteInvoker {

    private static final String BIND_LISTENER_METHOD = "bindListener";

    private static final Class<?>[] BIND_LISTENER_PARAM_TYPES = {IAsyncNotifyListener.class};

    private static final Object[] EMPTY_ARGS = new Object[0];

    /**
     * 执行类与实例的缓存，key统一为执行类全名
     * 插件重载时整体替换引用，读侧取局部变量快照，避免重建窗口期读不到实例
     * */
    private volatile Map<String, Object> instanceMap = new ConcurrentHashMap<>();

    /**
     * 记录来源于插件的key，重载时只清理插件部分，保留Class.forName兜底缓存
     * */
    private volatile Set<String> pluginSources = Collections.emptySet();

    /**
     * 反射方法缓存。每个执行点都靠 MethodUtils 全量扫描方法表来匹配重载方法太浪费，
     * (类, 方法名, 参数类型) 在插件不重载时是不变的
     * */
    private volatile Map<MethodKey, Method> methodCache = new ConcurrentHashMap<>();

    private final PluginManager pluginManager;

    public MethodInvoke(PluginManager pluginManager) {
        this.pluginManager = pluginManager;
        new Thread(this::loadPluginFromDisk).start();
    }

    /**
     * 重新扫描本地插件，以插件定义的最新实例覆盖缓存
     *
     * @return true表示实例表已按最新插件刷新
     * */
    public synchronized boolean loadPluginFromDisk() {
        List<Feature> features = pluginManager.loadPlugins();
        if (Objects.isNull(features)) {
            //加载失败时保留原有实例，不能把可用插件一起清掉
            log.warn("load plugin from disk failed, keep the current instance map");
            return false;
        }

        Map<String, Object> newMap = new ConcurrentHashMap<>(instanceMap);
        //先丢弃上一轮来自插件的实例，已下线的插件不会残留在内存中
        newMap.keySet().removeAll(pluginSources);
        Set<String> newSources = new HashSet<>();

        features.forEach(feature -> {
            List<FeatureDefine> featureDefines = feature.scanFeatureDefines();
            if (CollectionUtils.isEmpty(featureDefines)) {
                return;
            }

            featureDefines.forEach(featureDefine -> {
                String source = featureDefine.getSource();
                //ConcurrentHashMap不允许null键
                if (StringUtils.isBlank(source)) {
                    log.warn("feature define source is blank, skip it, className={}",
                            feature.getClass().getSimpleName());
                    return;
                }
                //直接覆盖，同名插件的新版本才能生效
                newMap.put(source, feature);
                newSources.add(source);
                log.info("load plugin instance source={} className={}", source,
                        feature.getClass().getName());
            });
        });

        instanceMap = newMap;
        pluginSources = newSources;
        //Method强引用着上一轮插件的Class，不换表整个插件ClassLoader都回收不掉
        methodCache = new ConcurrentHashMap<>();
        log.info("plugin instance map refreshed, plugin size={}", newSources.size());
        return true;
    }

    @Override
    public InvokerType type() {
        return InvokerType.METHOD;
    }

    public Object invoke(ExecutorUnit executorUnit, FeatureExecuteContext featureExecuteContext) {
        return invoke(executorUnit, featureExecuteContext, null);
    }

    @Override
    public Object invoke(ExecutorUnit executorUnit, FeatureExecuteContext featureExecuteContext,
                         IAsyncNotifyListener notifyListener) {
        try {
            Object[] objects = null;
            List<ParameterDefine> paramDefines = executorUnit.getParams();
            if (!CollectionUtils.isEmpty(paramDefines)) {
                objects = new Object[paramDefines.size()];
                for (int i = 0; i < paramDefines.size(); i++) {
                    objects[i] = convertDataToType(paramDefines.get(i));
                }
            }

            String service = executorUnit.getService();
            //取一次引用快照，避免与插件重载的整体替换竞争
            Map<String, Object> instances = instanceMap;
            Object instance = StringUtils.isBlank(service) ? null : instances.get(service);
            if (Objects.isNull(instance)) {
                Class<?> cls = Class.forName(service);
                instance = ConstructorUtils.invokeConstructor(cls);
                //key必须与上面的读取保持一致使用类名，之前用name会导致缓存永不命中
                Object exist = instanceMap.putIfAbsent(service, instance);
                if (Objects.nonNull(exist)) {
                    instance = exist;
                }
            }
            bindListenerIfNeed(notifyListener, instance);
            log.info("start invoke obj = {}", instance.getClass().getName());
            Object[] args = Objects.isNull(objects) ? EMPTY_ARGS : objects;
            //按运行时参数类型匹配方法与 MethodUtils.invokeMethod 的规则一致，只是把结果缓存下来
            Method method = findMethod(instance.getClass(), executorUnit.getMethod(),
                    ClassUtils.toClass(args));
            if (Objects.isNull(method)) {
                String paramError = findInvalidParamError(paramDefines, args);
                if (Objects.nonNull(paramError)) {
                    throw new IllegalArgumentException(paramError);
                }
                throw new NoSuchMethodException("No such accessible method: " + executorUnit.getMethod()
                        + "() on object: " + instance.getClass().getName());
            }
            return method.invoke(instance, args);
        } catch (Exception e) {
            log.error("invoke method error", e);
            String stringBuilder =
                    "invoke[ " + executorUnit.getService() + " ] method [ " + executorUnit.getMethod() + " ]\r\n" +
                            "\tat" + ExceptionUtils.getSimplifyError(unwrapInvocationTarget(e));
            ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
            executeDetailVo.setStatus(false);
            executeDetailVo.setErrorMessage(stringBuilder);
            if (Objects.nonNull(featureExecuteContext.getCountDownLatch())) {
                //如果异步用例执行失败，则将当前的异步用例等待直接释放
                featureExecuteContext.getCountDownLatch().countDown();
            }
            return executeDetailVo;
        }
    }

    /**
     * 反射调用会把目标方法抛出的异常包装成 InvocationTargetException，
     * 直接展示外层异常只能看到反射栈，这里取真实原因作为执行错误信息
     * */
    private static Throwable unwrapInvocationTarget(Throwable e) {
        if (e instanceof InvocationTargetException && Objects.nonNull(e.getCause())) {
            return e.getCause();
        }
        return e;
    }

    private void bindListenerIfNeed(IAsyncNotifyListener notifyListener, Object instance)
            throws IllegalAccessException, InvocationTargetException {
        if (Objects.isNull(notifyListener)) {
            return;
        }
        //插件没有声明bindListener时同样会每次白扫一遍方法表，一并走缓存
        Method method = findMethod(instance.getClass(), BIND_LISTENER_METHOD, BIND_LISTENER_PARAM_TYPES);
        if (Objects.nonNull(method)) {
            method.invoke(instance, notifyListener);
        }
    }

    /**
     * 先查方法缓存，未命中时做一次完整的参数类型匹配；找不到返回null，由调用方决定如何报错
     * */
    private Method findMethod(Class<?> targetClass, String methodName, Class<?>[] parameterTypes) {
        MethodKey key = new MethodKey(targetClass, methodName, parameterTypes);
        Map<MethodKey, Method> cache = methodCache;
        Method method = cache.get(key);
        if (Objects.nonNull(method)) {
            return method;
        }
        method = MethodUtils.getMatchingAccessibleMethod(targetClass, methodName, parameterTypes);
        if (Objects.nonNull(method)) {
            cache.putIfAbsent(key, method);
        }
        return method;
    }

    /**
     * 参数声明为数字或布尔类型但值没能转换成功时，反射会按运行时 String 类型找不到方法，
     * 直接抛 NoSuchMethodException 会掩盖真实原因，这里还原成可读的参数错误
     * */
    private static String findInvalidParamError(List<ParameterDefine> paramDefines, Object[] args) {
        if (CollectionUtils.isEmpty(paramDefines) || Objects.isNull(args)) {
            return null;
        }
        for (int i = 0; i < paramDefines.size() && i < args.length; i++) {
            ParameterDefine paramDefine = paramDefines.get(i);
            if (Objects.isNull(paramDefine) || !isScalarParamType(paramDefine.getType())) {
                continue;
            }
            Object value = args[i];
            if (Objects.isNull(value)) {
                return "参数[" + paramDefine.getParamKey() + "]不能为空，期望类型为"
                        + paramDefine.getType();
            }
            if (value instanceof String) {
                String text = ((String) value).trim();
                if (text.isEmpty()) {
                    return "参数[" + paramDefine.getParamKey() + "]不能为空，期望类型为"
                            + paramDefine.getType();
                }
                return "参数[" + paramDefine.getParamKey() + "]的值[" + value + "]无法转换为"
                        + paramDefine.getType() + "类型";
            }
        }
        return null;
    }

    private static boolean isScalarParamType(String type) {
        return ParamValueType.Integer.name().equals(type)
                || ParamValueType.Long.name().equals(type)
                || ParamValueType.Float.name().equals(type)
                || ParamValueType.Double.name().equals(type)
                || ParamValueType.Boolean.name().equals(type);
    }

    /**
     * 方法缓存的键。目标类直接参与相等判断，不同ClassLoader加载的同名类不会串用彼此的方法
     * */
    private static final class MethodKey {

        private final Class<?> targetClass;
        private final String methodName;
        private final Class<?>[] parameterTypes;
        private final int hashCode;

        private MethodKey(Class<?> targetClass, String methodName, Class<?>[] parameterTypes) {
            this.targetClass = targetClass;
            this.methodName = methodName;
            this.parameterTypes = parameterTypes;
            this.hashCode = 31 * (31 * targetClass.hashCode() + methodName.hashCode())
                    + Arrays.hashCode(parameterTypes);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof MethodKey)) {
                return false;
            }
            MethodKey other = (MethodKey) o;
            return hashCode == other.hashCode && Objects.equals(targetClass, other.targetClass)
                    && Objects.equals(methodName, other.methodName)
                    && Arrays.equals(parameterTypes, other.parameterTypes);
        }

        @Override
        public int hashCode() {
            return hashCode;
        }
    }

    /**
     * 插件参数在配置里存的是文本，交给 {@link ParamValueCaster} 按声明类型还原
     */
    public static Object convertDataToType(ParameterDefine paramDefine) {
        if (Objects.isNull(paramDefine.getValue())) {
            return null;
        }
        return ParamValueCaster.cast(paramDefine.getValue(), paramDefine.getType());
    }
}
