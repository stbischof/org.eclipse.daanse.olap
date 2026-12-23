/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.calc.base.compiler;

import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.DimensionCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.calc.LevelCalc;
import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.calc.compiler.CompileHook;
import org.eclipse.daanse.olap.api.calc.compiler.CompileRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompilerFactory;
import org.eclipse.daanse.olap.api.calc.compiler.ParameterSlot;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.visit.QueryComponentVisitor;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.api.calc.ConstantCalc;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.calc.base.constant.ConstantIntegerCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.common.ParameterImpl;
import org.eclipse.daanse.olap.exceptions.ResultStyleException;
import org.eclipse.daanse.olap.api.exception.TypeConversionException;
import org.eclipse.daanse.olap.calc.base.util.HierarchyDependsChecker;
import org.eclipse.daanse.olap.query.component.HierarchyExpressionImpl;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.NullLiteralImpl;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.eclipse.daanse.olap.query.component.StringLiteralImpl;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the expression compiler makes of constants, elements, lists, parameters and styles. */
class StandardExpressionCompilerTest {

    static final FakeHierarchy GEO = Fake.hierarchy("Geo").withAll().level("City").members("Jena", "Erfurt").build();
    static final Evaluator EVALUATOR = Fake.evaluator().build();

    static StandardExpressionCompiler compiler(List<ResultStyle> styles) {
        return new StandardExpressionCompiler(EVALUATOR, null, styles);
    }

    static Expression number(String value) {
        return NumericLiteralImpl.create(new BigDecimal(value));
    }

    /** An expression that compiles to a given calc, for the list rules. */
    static Expression yielding(Type type, Calc<?> calc) {
        return new Expression() {
            @Override
            public Expression cloneExp() {
                return this;
            }

            @Override
            public DataType getCategory() {
                return DataType.SET;
            }

            @Override
            public Type getType() {
                return type;
            }

            @Override
            public void unparse(PrintWriter pw) {
                pw.print("<set>");
            }

            @Override
            public Expression accept(Validator validator) {
                return this;
            }

            @Override
            public Calc<?> accept(ExpressionCompiler compiler) {
                return calc;
            }

            @Override
            public Object accept(QueryComponentVisitor visitor) {
                return null;
            }
        };
    }

    // ---- 001 CompileRequest.as: the typed calc, the style only during the call -----------------------------------

    @Test
    void compileAsGivesTheTypedCalcAndRestoresTheStyles() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.LIST_ONLY);
        Member jena = GEO.getLevels().get(1).getMembers().get(0);
        Calc<?> member = compiler.compile(new MemberExpressionImpl(jena), CompileRequest.as(MemberType.Unknown, ResultStyle.ITERABLE_ANY));
        assertThat(member).isInstanceOf(MemberCalc.class);
        assertThat(compiler.getAcceptableResultStyles()).isEqualTo(ResultStyle.LIST_ONLY);
        Calc<?> number = compiler.compile(number("3"), CompileRequest.as(NumericType.INSTANCE, ResultStyle.ANY_LIST));
        // an integer literal keeps its type by its size, as Analysis Services types it
        assertThat(number.evaluate(EVALUATOR)).isEqualTo((short) 3);
        assertThat(compiler.getAcceptableResultStyles()).isEqualTo(ResultStyle.LIST_ONLY);
        // also when the compilation throws
        assertThatThrownBy(() -> compiler.compile(new Expression() {
            @Override public Expression cloneExp() { return this; }
            @Override public DataType getCategory() { return DataType.STRING; }
            @Override public Type getType() { return StringType.INSTANCE; }
            @Override public void unparse(PrintWriter pw) { }
            @Override public Expression accept(Validator validator) { return this; }
            @Override public Calc<?> accept(ExpressionCompiler c) { throw new IllegalStateException("boom"); }
            @Override public Object accept(QueryComponentVisitor visitor) { return null; }
        }, CompileRequest.as(null, ResultStyle.ITERABLE_ANY))).hasMessage("boom");
        assertThat(compiler.getAcceptableResultStyles()).isEqualTo(ResultStyle.LIST_ONLY);
    }

    // ---- 002 constants fold as the runtime would read them -----------------------------------------------

    @ParameterizedTest
    @CsvSource({ "2.7, 2", "2, 2", "-3.9, -3", "0, 0" })
    void anIntegerPositionTruncatesAConstant(String literal, int expected) {
        IntegerCalc calc = compiler(ResultStyle.ANY_LIST).compileInteger(number(literal));
        assertThat(calc).isInstanceOf(ConstantCalc.class);
        assertThat(calc.evaluate(EVALUATOR)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({ "1, true", "-1, true", "0.5, true", "0, false", "0.0, false", "7, true" })
    void aBooleanPositionReadsEveryNumberButNoughtAsTrue(String literal, boolean expected) {
        BooleanCalc calc = compiler(ResultStyle.ANY_LIST).compileBoolean(number(literal));
        assertThat(calc).isInstanceOf(ConstantCalc.class);
        assertThat(calc.evaluate(EVALUATOR)).isEqualTo(expected);
    }

    @Test
    void nullAndTextConstants() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.ANY_LIST);
        assertThat(compiler.compileInteger(NullLiteralImpl.nullValue).evaluate(EVALUATOR)).isNull();
        assertThat(compiler.compileBoolean(NullLiteralImpl.nullValue).evaluate(EVALUATOR)).isEqualTo(NullSemantics.BOOLEAN_NULL);   // the engine's null of the truth values
        StringCalc text = compiler.compileString(StringLiteralImpl.create("abc"));
        assertThat(text.evaluate(EVALUATOR)).isEqualTo("abc");
        assertThat(compiler.compileDouble(number("2.5")).evaluate(EVALUATOR)).isEqualTo(2.5);
    }

    // ---- 003 a text in a boolean or double position ----------------------------------------------------------

    @Test
    void aTextInABooleanPositionIsRefusedByType() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.ANY_LIST);
        assertThatThrownBy(() -> compiler.compileBoolean(StringLiteralImpl.create("x")))
                .isInstanceOf(TypeConversionException.class).hasMessageContaining("Cannot convert").hasMessageContaining("String").hasMessageContaining("Boolean");
    }

    // ---- 004 parameters -------------------------------------------------------------------------------------

    @Test
    void parametersGetSlotsInOrderAndARefusedValueLeavesTheSlotAlone() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.ANY_LIST);
        ParameterImpl first = new ParameterImpl("first", number("1"), "one", NumericType.INSTANCE);
        ParameterImpl second = new ParameterImpl("second", StringLiteralImpl.create("b"), "two", StringType.INSTANCE);
        ParameterSlot slotOne = compiler.registerParameter(first);
        ParameterSlot slotTwo = compiler.registerParameter(second);
        assertThat(slotOne.getIndex()).isEqualTo(0);
        assertThat(slotTwo.getIndex()).isEqualTo(1);
        assertThat(compiler.registerParameter(first)).isSameAs(slotOne);
        assertThat(slotOne.getDefaultValueCalc().evaluate(EVALUATOR)).isEqualTo(1.0);
        assertThat(slotTwo.getDefaultValueCalc().evaluate(EVALUATOR)).isEqualTo("b");

        Member jena = GEO.getLevels().get(1).getMembers().get(0);
        ParameterImpl set = new ParameterImpl("set", new MemberExpressionImpl(jena), "a member", MemberType.forMember(jena));
        ParameterSlotImpl slot = (ParameterSlotImpl) compiler.registerParameter(set);
        slot.setParameterValue(jena, true);
        assertThat(slot.getParameterValue()).isSameAs(jena);
        // a refused value leaves the slot as it was
        assertThatThrownBy(() -> slot.setParameterValue(List.of(1, 2), true)).isInstanceOf(IllegalArgumentException.class);
        assertThat(slot.getParameterValue()).isSameAs(jena);
    }

    // ---- 005 an expression of another kind in an element position -------------------------------------------

    @Test
    void aHierarchyAsAMemberIsItsCurrentMemberAndNullIsRefused() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.ANY_LIST);
        MemberCalc current = compiler.compileMember(new HierarchyExpressionImpl(GEO));
        assertThat(current.getType()).isInstanceOf(MemberType.class);
        assertThat(((MemberType) current.getType()).getHierarchy()).isEqualTo(GEO);
        Member jena = GEO.getLevels().get(1).getMembers().get(0);
        assertThat(compiler.compileTuple(new MemberExpressionImpl(jena)).getType().getArity()).isEqualTo(1);
        assertThat(compiler.compileLevel(new MemberExpressionImpl(jena)).getType()).isNotNull();
        assertThatThrownBy(() -> compiler.compileMember(NullLiteralImpl.nullValue)).hasMessageContaining("NULL");
        assertThatThrownBy(() -> compiler.compileLevel(NullLiteralImpl.nullValue)).hasMessageContaining("NULL");
        assertThatThrownBy(() -> compiler.compileMember(number("1"))).isInstanceOf(RuntimeException.class);
    }

    // ---- 006 a list for a consumer -------------------------------------------------------------------------------

    @Test
    void aListConsumerTakesListThenIterableAndCopiesOnlyWhenAsked() {
        StandardExpressionCompiler compiler = compiler(ResultStyle.ANY_LIST);
        Type setType = new SetType(MemberType.forHierarchy(GEO));
        TupleListCalc list = new AbstractNestedTupleListCalc(setType, new Calc[0]) {
            @Override
            public TupleList evaluateInternal(Evaluator evaluator) {
                return TupleCollections.createList(1);
            }

            @Override
            public ResultStyle getResultStyle() {
                return ResultStyle.LIST;   // promised as a list that must not be changed
            }
        };
        assertThat(compiler.compileList(yielding(setType, list))).isSameAs(list);
        TupleListCalc copy = compiler.compileMutableList(yielding(setType, list));
        assertThat(copy).describedAs("a LIST calc is wrapped for a mutable consumer").isNotSameAs(list);
        assertThatThrownBy(() -> compiler.compileList(number("1"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must be a set");
    }

    // ---- 008 the message of a style mismatch ----------------------------------------------------------------------

    @Test
    void aStyleMismatchNamesBothLists() {
        assertThatThrownBy(() -> ResultStyleException.generate(ResultStyle.LIST_ONLY, ResultStyle.ITERABLE_ONLY))
                .isInstanceOf(ResultStyleException.class).hasMessage("Producer expected ResultStyles: {LIST} but Consumer wanted: {ITERABLE}");
        assertThatThrownBy(() -> ResultStyleException.generate(List.of(), ResultStyle.MUTABLELIST_ONLY))
                .hasMessage("Producer expected ResultStyles: {} but Consumer wanted: {MUTABLE_LIST}");
        assertThatThrownBy(() -> { throw ResultStyleException.generateBadType(ResultStyle.ANY_LIST, ResultStyle.VALUE); })
                .hasMessageStartingWith("Wanted ResultStyles: {").hasMessageContaining("but got: VALUE");
    }

    // ---- 009 the depends checker -------------------------------------------------------------------------------------

    @Test
    void theDependsCheckerSkipsNullChildrenAndTrustsAFirstChildThatYieldsTheHierarchy() {
        Hierarchy geo = GEO;
        Calc<?> depends = Calcs.dependingOn(Calcs.of(1.0), geo);
        Calc<?> free = Calcs.of(2.0);
        assertThat(HierarchyDependsChecker.checkAnyDependsOnChildren(new Calc[] { free, depends }, geo)).isTrue();
        assertThat(HierarchyDependsChecker.checkAnyDependsOnChildren(new Calc[] { null, free }, geo)).isFalse();
        assertThat(HierarchyDependsChecker.checkAnyDependsOnChildren(new Calc[] { null, depends }, geo)).isTrue();
        assertThat(HierarchyDependsChecker.checkAnyDependsButFirst(new Calc[0], geo)).isFalse();
        assertThat(HierarchyDependsChecker.checkAnyDependsButFirst(new Calc[] { null, depends }, geo)).describedAs("a null first child is skipped").isTrue();
        Member jena = geo.getLevels().get(1).getMembers().get(0);
        Calc<?> yieldsGeo = Calcs.of(jena);
        assertThat(HierarchyDependsChecker.checkAnyDependsButFirst(new Calc[] { yieldsGeo, depends }, geo)).describedAs("a first child yielding the hierarchy lifts the dependency").isFalse();
        assertThat(HierarchyDependsChecker.butDepends(new Calc[0], geo)).isTrue();
        assertThat(HierarchyDependsChecker.butDepends(new Calc[] { yieldsGeo }, geo)).isFalse();
        assertThat(HierarchyDependsChecker.butDepends(new Calc[] { yieldsGeo, depends }, geo)).isTrue();
    }

    // ---- 012 the hooks ---------------------------------------------------------------------------------------------------

    /**
     * Every entry passes the hooks once and in order: a typed entry is one compile, not its steps (an integer is a
     * scalar, then converted, and is hulled once), and a request of CompileRequest.as is an entry like the others -- the decorators that the
     * hooks replace missed it.
     */
    @Test
    void theHooksSeeEveryEntryOnceAndInOrder() {
        List<String> seen = new ArrayList<>();
        CompileHook first = (exp, calc, request) -> {
            seen.add("first " + exp.getClass().getSimpleName() + " " + request.kind());
            return calc;
        };
        CompileHook second = (exp, calc, request) -> {
            seen.add("second");
            return calc;
        };
        StandardExpressionCompiler compiler = new StandardExpressionCompiler(EVALUATOR, null, ResultStyle.ANY_LIST,
                List.of(first, second));

        assertThat(compiler.compileInteger(number("4")).evaluate(EVALUATOR)).isEqualTo(4);
        assertThat(seen).containsExactly("first NumericLiteralImpl INTEGER", "second");
        seen.clear();
        compiler.compile(number("5"), CompileRequest.as(null, ResultStyle.ANY_LIST));
        assertThat(seen).containsExactly("first NumericLiteralImpl ANY", "second");
    }

    /** What the last hook hands back is what the caller gets; each hook gets the hull of the one before. */
    @Test
    void theCallerGetsTheHullOfTheLastHook() {
        IntegerCalc hull = new ConstantIntegerCalc(
                CalcAdapters.INTEGER_TYPE, 7);
        List<Calc<?>> handed = new ArrayList<>();
        StandardExpressionCompiler compiler = new StandardExpressionCompiler(EVALUATOR, null, ResultStyle.ANY_LIST,
                List.of((exp, calc, request) -> hull, (exp, calc, request) -> {
                    handed.add(calc);
                    return calc;
                }));

        assertThat(compiler.compileInteger(number("4"))).isSameAs(hull);
        assertThat(handed).containsExactly(hull);
    }

    /**
     * Every compile entry of the interface reaches the one way in exactly once, with a request: a compiler hooks
     * there and so sees every entry, by construction (C1/C3).
     */
    @Test
    void everyCompileEntryReachesTheOneWayInOnce() throws Exception {
        ClassLoader loader = getClass().getClassLoader();
        List<CompileRequest> asked = new ArrayList<>();
        ExpressionCompiler compiler = new ExpressionCompiler() {
            @Override
            public Calc<?> compile(Expression exp, CompileRequest request) {
                asked.add(request);
                // a calc of the kind asked, as a real compiler hands back: the typed entries cast what they get
                return (Calc<?>) Proxy.newProxyInstance(loader, new Class<?>[] { kindOf(request) },
                        (p, m, a) -> null);
            }

            @Override
            public Evaluator getEvaluator() {
                return EVALUATOR;
            }

            @Override
            public Validator getValidator() {
                return null;
            }

            @Override
            public ParameterSlot registerParameter(Parameter parameter) {
                return null;
            }

            @Override
            public List<ResultStyle> getAcceptableResultStyles() {
                return ResultStyle.ANY_LIST;
            }
        };
        int entries = 0;
        for (Method method : ExpressionCompiler.class.getMethods()) {
            if (!method.getName().startsWith("compile")) {
                continue;
            }
            Object[] args = new Object[method.getParameterCount()];
            Class<?>[] types = method.getParameterTypes();
            for (int i = 0; i < args.length; i++) {
                args[i] = types[i] == Expression.class ? number("1")
                        : types[i] == List.class ? ResultStyle.ANY_LIST
                                : types[i] == boolean.class ? Boolean.FALSE
                                        : types[i] == CompileRequest.class
                                                ? CompileRequest.ANY
                                                : null;
            }
            asked.clear();
            method.invoke(compiler, args);
            assertThat(asked).describedAs(method.toString()).hasSize(1);
            entries++;
        }
        assertThat(entries).describedAs("the compile entries of the interface").isGreaterThanOrEqualTo(15);
    }

    private static Class<?> kindOf(CompileRequest request) {
        return switch (request.kind()) {
        case MEMBER -> MemberCalc.class;
        case LEVEL -> LevelCalc.class;
        case DIMENSION -> DimensionCalc.class;
        case HIERARCHY -> HierarchyCalc.class;
        case INTEGER -> IntegerCalc.class;
        case STRING -> StringCalc.class;
        case DATE_TIME -> DateTimeCalc.class;
        case BOOLEAN -> BooleanCalc.class;
        case DOUBLE -> DoubleCalc.class;
        case TUPLE -> TupleCalc.class;
        case LIST, MUTABLE_LIST -> TupleListCalc.class;
        case ITERABLE -> TupleIteratorCalc.class;
        default -> Calc.class;
        };
    }

    /**
     * Only a request of kind ANY carries a result type and styles; {@code as} asks for styles as compileAs did, and
     * only a mutable list is mutable.
     */
    @Test
    void aRequestOfAKindCarriesNoResultTypeOrStyles() {
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new CompileRequest(
                        CompileRequest.Kind.DOUBLE, null,
                        ResultStyle.ANY_LIST));
        Assertions.assertThrows(NullPointerException.class,
                () -> CompileRequest.as(null, null));
        assertThat(CompileRequest.MUTABLE_LIST.mutable()).isTrue();
        assertThat(CompileRequest.LIST.mutable()).isFalse();
        assertThat(CompileRequest.as(null, ResultStyle.ITERABLE_ONLY)
                .styles()).isSameAs(ResultStyle.ITERABLE_ONLY);
    }

    // ---- 013 the factory --------------------------------------------------------------------------------------------------

    @Test
    void theFactoryDefaultsToAnyListAndMakesANewCompilerEachTime() {
        BaseExpressionCompilerFactory factory = new BaseExpressionCompilerFactory();
        ExpressionCompiler one = factory.createExpressionCompiler(EVALUATOR, null);
        ExpressionCompiler two = factory.createExpressionCompiler(EVALUATOR, null);
        assertThat(one).isInstanceOf(StandardExpressionCompiler.class).isNotSameAs(two);
        assertThat(one.getAcceptableResultStyles()).isEqualTo(ResultStyle.ANY_LIST);
        assertThat(one.getEvaluator()).isSameAs(EVALUATOR);
        ExpressionCompilerFactory recording = (evaluator, validator, styles, hooks) -> new StandardExpressionCompiler(evaluator, validator, styles, hooks);
        assertThat(recording.createExpressionCompiler(EVALUATOR, null).getAcceptableResultStyles()).isEqualTo(ResultStyle.ANY_LIST);
    }
}
