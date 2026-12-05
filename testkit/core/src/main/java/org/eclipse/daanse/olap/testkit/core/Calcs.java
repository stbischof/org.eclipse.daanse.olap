/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.DimensionCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.LevelCalc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.profile.CalculationProfile;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;

/**
 * Child calcs for calc tests without mocks: constants, nulls, failing and computing calcs of the
 * requested calc interface, for example {@code new PlusCalc(type, Calcs.of(3.0), Calcs.nullDouble())}.
 */
public final class Calcs {

    private record Profile(Class<?> clazz, Optional<String> name, Type type, ResultStyle resultStyle,
            long nanos, long ownNanos, long elements, long elementsSquared,
            Map<String, Object> additionalValues, List<CalculationProfile> childProfiles)
            implements CalculationProfile {
    }

    private Calcs() {
    }

    /**
     * @return a double calc answering the value
     */
    public static DoubleCalc of(double value) {
        return constant(DoubleCalc.class, NumericType.INSTANCE, value, "Calcs.of(" + value + ")");
    }

    /**
     * @return an integer calc answering the value
     */
    public static IntegerCalc of(int value) {
        return constant(IntegerCalc.class, NumericType.INSTANCE, value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a boolean calc answering the value
     */
    public static BooleanCalc of(boolean value) {
        return constant(BooleanCalc.class, BooleanType.INSTANCE, value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a string calc answering the value
     */
    public static StringCalc of(String value) {
        return constant(StringCalc.class, StringType.INSTANCE, value, "Calcs.of(\"" + value + "\")");
    }

    /**
     * @return a member calc answering the member, typed by its level
     */
    public static MemberCalc of(Member value) {
        return constant(MemberCalc.class, MemberType.forMember(value), value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a level calc answering the level
     */
    public static LevelCalc of(Level value) {
        return constant(LevelCalc.class, LevelType.forLevel(value), value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a hierarchy calc answering the hierarchy
     */
    public static HierarchyCalc of(Hierarchy value) {
        return constant(HierarchyCalc.class, HierarchyType.forHierarchy(value), value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a dimension calc answering the dimension
     */
    public static DimensionCalc of(Dimension value) {
        return constant(DimensionCalc.class, DimensionType.forDimension(value), value, "Calcs.of(" + value + ")");
    }

    /**
     * @return a double calc answering null
     */
    public static DoubleCalc nullDouble() {
        return constant(DoubleCalc.class, NumericType.INSTANCE, null, "Calcs.nullDouble()");
    }

    /**
     * @return an integer calc answering null
     */
    public static IntegerCalc nullInteger() {
        return constant(IntegerCalc.class, NumericType.INSTANCE, null, "Calcs.nullInteger()");
    }

    /**
     * @return a boolean calc answering null
     */
    public static BooleanCalc nullBoolean() {
        return constant(BooleanCalc.class, BooleanType.INSTANCE, null, "Calcs.nullBoolean()");
    }

    /**
     * @return a string calc answering null
     */
    public static StringCalc nullString() {
        return constant(StringCalc.class, StringType.INSTANCE, null, "Calcs.nullString()");
    }

    /**
     * @return a member calc answering null
     */
    public static MemberCalc nullMember() {
        return constant(MemberCalc.class, MemberType.Unknown, null, "Calcs.nullMember()");
    }

    /**
     * @return a calc of the given interface that throws the error on every evaluation
     */
    public static <C extends Calc<?>> C failing(Class<C> calcType, RuntimeException error) {
        return calc(calcType, typeOf(calcType), evaluator -> {
            throw error;
        }, Set.of(), "Calcs.failing(" + error + ")");
    }

    /**
     * @return a calc of the given interface that computes each value from the evaluator
     */
    public static <C extends Calc<?>> C answering(Class<C> calcType, Function<Evaluator, ?> values) {
        return calc(calcType, typeOf(calcType), values, Set.of(), "Calcs.answering(" + calcType.getSimpleName() + ")");
    }

    /**
     * @return the same calc, but depending on exactly the given hierarchies
     */
    public static <C extends Calc<?>> C dependingOn(C calc, Hierarchy... hierarchies) {
        Set<Hierarchy> dependencies = new LinkedHashSet<>(List.of(hierarchies));
        return delegating(calc, calc + " depending on " + dependencies, (method, args) -> {
            if (method.getName().equals("dependsOn")) {
                return Optional.of(dependencies.contains(args[0]));
            }
            return Optional.empty();
        });
    }

    private static <C extends Calc<?>> C constant(Class<C> calcType, Type type, Object value, String label) {
        return calc(calcType, type, evaluator -> value, Set.of(), label);
    }

    private static <C extends Calc<?>> C calc(Class<C> calcType, Type type, Function<Evaluator, ?> body,
            Set<Hierarchy> dependencies, String label) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return objectMethod(proxy, method, args, label);
            }
            return switch (method.getName()) {
            case "evaluate" -> body.apply((Evaluator) args[0]);
            case "dependsOn" -> dependencies.contains(args[0]);
            case "getType" -> type;
            case "getResultStyle" -> resultStyleOf(calcType);
            case "getCalculationProfile" -> new Profile(calcType, Optional.empty(), type, resultStyleOf(calcType),
                    0, 0, 0, 0, Map.of(), List.of());
            default -> {
                if (method.isDefault()) {
                    yield InvocationHandler.invokeDefault(proxy, method, args);
                }
                throw Refusing.refused(calcType, method.getName(), label);
            }
            };
        };
        return calcType.cast(Proxy.newProxyInstance(calcType.getClassLoader(), new Class<?>[] { calcType }, handler));
    }

    @FunctionalInterface
    interface Intercept {
        Optional<Object> answer(Method method, Object[] args) throws Throwable;
    }

    @SuppressWarnings("unchecked")
    static <C extends Calc<?>> C delegating(C calc, String label, Intercept intercept) {
        Class<?>[] interfaces = calcInterfacesOf(calc.getClass()).toArray(new Class<?>[0]);
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return objectMethod(proxy, method, args, label);
            }
            Optional<Object> answer = intercept.answer(method, args);
            if (answer.isPresent()) {
                return answer.get();
            }
            try {
                return method.invoke(calc, args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        };
        return (C) Proxy.newProxyInstance(Calcs.class.getClassLoader(), interfaces, handler);
    }

    private static Set<Class<?>> calcInterfacesOf(Class<?> type) {
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Class<?> candidate : c.getInterfaces()) {
                if (Calc.class.isAssignableFrom(candidate)) {
                    interfaces.add(candidate);
                }
            }
        }
        return interfaces;
    }

    private static Object objectMethod(Object proxy, Method method, Object[] args, String label) {
        return switch (method.getName()) {
        case "equals" -> proxy == args[0];
        case "hashCode" -> System.identityHashCode(proxy);
        default -> label;
        };
    }

    private static ResultStyle resultStyleOf(Class<?> calcType) {
        if (TupleListCalc.class.isAssignableFrom(calcType)) {
            return ResultStyle.LIST;
        }
        if (TupleIteratorCalc.class.isAssignableFrom(calcType)) {
            return ResultStyle.ITERABLE;
        }
        return ResultStyle.VALUE;
    }

    private static Type typeOf(Class<?> calcType) {
        if (DoubleCalc.class.isAssignableFrom(calcType) || IntegerCalc.class.isAssignableFrom(calcType)) {
            return NumericType.INSTANCE;
        }
        if (BooleanCalc.class.isAssignableFrom(calcType)) {
            return BooleanType.INSTANCE;
        }
        if (StringCalc.class.isAssignableFrom(calcType)) {
            return StringType.INSTANCE;
        }
        if (DateTimeCalc.class.isAssignableFrom(calcType)) {
            return DateTimeType.INSTANCE;
        }
        if (MemberCalc.class.isAssignableFrom(calcType)) {
            return MemberType.Unknown;
        }
        if (LevelCalc.class.isAssignableFrom(calcType)) {
            return LevelType.Unknown;
        }
        if (HierarchyCalc.class.isAssignableFrom(calcType)) {
            return HierarchyType.Unknown;
        }
        if (DimensionCalc.class.isAssignableFrom(calcType)) {
            return DimensionType.Unknown;
        }
        return ScalarType.INSTANCE;
    }
}
