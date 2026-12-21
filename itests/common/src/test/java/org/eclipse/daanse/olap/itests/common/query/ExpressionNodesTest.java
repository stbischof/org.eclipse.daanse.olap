/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ConstantCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.DimensionExpression;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.HierarchyExpression;
import org.eclipse.daanse.olap.api.query.component.LevelExpression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.api.query.component.MemberExpression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.query.component.visit.QueryComponentVisitor;
import org.eclipse.daanse.olap.api.query.component.visit.Visitee;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NullType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantStringCalc;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.def.cast.CaseTestResolver;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.query.component.AbstractLiteralImpl;
import org.eclipse.daanse.olap.query.component.DimensionExpressionImpl;
import org.eclipse.daanse.olap.query.component.HierarchyExpressionImpl;
import org.eclipse.daanse.olap.query.component.LevelExpressionImpl;
import org.eclipse.daanse.olap.query.component.MdxVisitorImpl;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.NullLiteralImpl;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.eclipse.daanse.olap.query.component.QueryImpl;
import org.eclipse.daanse.olap.query.component.ResolvedFunCallImpl;
import org.eclipse.daanse.olap.query.component.StringLiteralImpl;
import org.eclipse.daanse.olap.query.component.SymbolLiteralImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The nodes of a resolved expression: literals, element expressions, resolved calls and the visitor that walks them;
 * how each is built, cloned, validated, typed, compiled and written back.
 *
 * <pre>
 * Product (All): Tea, Mug      Amount: Tea 10, Mug 7
 * probe call: Probe(a, b) -&gt; STRING, unparses as "Probe[n]", compiles to a constant text
 * </pre>
 */
class ExpressionNodesTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Product", "Tea").value("Amount", 10).add()
                .fact("Sales").at("Product", "Mug").value("Amount", 7).add());
    }

    static String unparse(Expression expression) {
        StringWriter text = new StringWriter();
        try (PrintWriter pw = new PrintWriter(text)) {
            expression.unparse(pw);
        }
        return text.toString();
    }

    static Query parse(World world, String formula) {
        return (Query) world.connection().parseStatement(
                "WITH MEMBER [Measures].[X] AS " + formula + " SELECT {[Measures].[X]} ON 0 FROM [Sales]");
    }

    /** Remembers which visit methods were called, in order, and answers each with its own name. */
    static class Recorder extends MdxVisitorImpl {
        final List<String> seen = new ArrayList<>();

        private Object see(String what) {
            seen.add(what);
            return what;
        }

        @Override
        public Object visitMemberExpression(MemberExpression e) {
            return see("member " + e.getMember().getName());
        }

        @Override
        public Object visitLevelExpression(LevelExpression e) {
            return see("level");
        }

        @Override
        public Object visitHierarchyExpression(HierarchyExpression e) {
            return see("hierarchy");
        }

        @Override
        public Object visitDimensionExpression(DimensionExpression e) {
            return see("dimension");
        }

        @Override
        public Object visitResolvedFunCall(ResolvedFunCall call) {
            return see("call " + call.getArgCount());
        }

        @Override
        public Object visitLiteral(Literal<?> literal) {
            return see("literal");
        }
    }

    // ---- 001 a measure that is only a literal --------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "double quotes           ; \"abc\"            ; abc",
            "double quotes in quotes ; ' \"abc\" '         ; abc",
            "single quotes in quotes ; ' ''abc'' '         ; abc",
            "an integer              ; 1234               ; 1,234",
            "a number with .0        ; 2.0                ; 2" }, quoteCharacter = '`')
    void aLiteralMeasureShowsItsValueInEveryCellAndDependsOnNoHierarchy(String form, String formula, String shown) {
        try (World world = shop()) {
            var cells = world.run("WITH MEMBER [Measures].[X] AS " + formula
                    + " SELECT {[Measures].[X]} ON 0, {[Product].[Product].[Tea], [Product].[Product].[Mug]} ON 1 FROM [Sales]")
                    .view().orElseThrow().cells();
            assertThat(cells).hasSize(2).allSatisfy(c -> assertThat(c.formattedValue()).isEqualTo(shown));

            Query query = parse(world, formula);
            Calc<?> calc = ((QueryImpl) query).compileExpression(query.getFormulas()[0].getExpression(), true, null);
            List<Hierarchy> hierarchies = world.cube("Sales").getHierarchies();
            assertThat(hierarchies).isNotEmpty();
            assertThat(hierarchies).as("hierarchies the literal depends on").noneMatch(calc::dependsOn);
        }
    }

    // ---- 002 NULL, text and symbol literals -----------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "NULL", "TEXT", "SYMBOL" })
    void aLiteralKeepsItsValueAndIsItsOwnCloneAndValidation(String kind) {
        AbstractLiteralImpl<?> literal = switch (kind) {
            case "NULL" -> NullLiteralImpl.nullValue;
            case "TEXT" -> StringLiteralImpl.create("x y");
            default -> SymbolLiteralImpl.create("ASC");
        };
        Object value = switch (kind) {
            case "NULL" -> null;
            case "TEXT" -> "x y";
            default -> "ASC";
        };
        assertThat(literal.getValue()).isEqualTo(value);
        assertThat(literal.cloneExp()).isSameAs(literal);
        assertThat(literal.accept((Validator) null)).isSameAs(literal);
    }

    @Test
    void theNullLiteralIsOneInstanceOfCategoryNullWithAConstantNullCalc() {
        NullLiteralImpl nil = NullLiteralImpl.nullValue;
        assertThat(nil.getCategory()).isEqualTo(DataType.NULL);
        assertThat(nil.getType()).isSameAs(NullType.INSTANCE);
        Calc<?> calc = nil.accept((ExpressionCompiler) null);
        assertThat(calc).isInstanceOf(ConstantCalc.class);
        assertThat(calc.evaluate(null)).isNull();
        assertThat(unparse(nil)).isEqualTo("NULL");
        assertThat(Arrays.stream(NullLiteralImpl.class.getDeclaredConstructors()))
                .as("no way to a second instance").allMatch(c -> Modifier.isPrivate(c.getModifiers()));
        try (World world = shop()) {
            assertThat(parse(world, "NULL").getFormulas()[0].getExpression()).as("NULL in a query").isSameAs(nil);
        }
    }

    // ---- 003 numeric literals --------------------------------------------------------------------------------

    @Test
    void aNumericLiteralHoldsItsExactValueAndSharesZeroAndPlusMinusOne() {
        for (BigDecimal shared : List.of(BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ONE.negate())) {
            assertThat(NumericLiteralImpl.create(shared)).as(shared.toPlainString()).isSameAs(NumericLiteralImpl.create(shared));
        }
        assertThat(NumericLiteralImpl.create(BigDecimal.ZERO)).isSameAs(NumericLiteralImpl.zero);
        assertThat(NumericLiteralImpl.create(new BigDecimal("1.0")).getValue()).isEqualByComparingTo(BigDecimal.ONE);

        BigDecimal exact = new BigDecimal("0.1000000000000000000001");
        NumericLiteralImpl literal = NumericLiteralImpl.create(exact);
        assertThat(literal.getValue()).isEqualTo(exact);
        assertThat(literal.getCategory()).isEqualTo(DataType.NUMERIC);
        assertThat(NumericLiteralImpl.create(new BigDecimal("2.9")).getIntValue()).isEqualTo(2);
        assertThat(NumericLiteralImpl.create(new BigDecimal("-2.9")).getIntValue()).isEqualTo(-2);

        Calc<?> calc = NumericLiteralImpl.create(new BigDecimal("2.5")).accept((ExpressionCompiler) null);
        assertThat(calc).isInstanceOf(ConstantDoubleCalc.class);
        assertThat(calc.evaluate(null)).isEqualTo(2.5);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "1E+20", "1E-20", "123456789012345678901234567890", "0.000000000000000000001", "12345.678" })
    void theTextOfANumericLiteralReadsBackToTheSameValue(String number) {
        BigDecimal value = new BigDecimal(number);
        String text = unparse(NumericLiteralImpl.create(value));
        try (World world = shop()) {
            Expression read = parse(world, text).getFormulas()[0].getExpression();
            assertThat(read).as("'" + text + "' read back").isInstanceOf(NumericLiteralImpl.class);
            assertThat(((NumericLiteralImpl) read).getValue()).as("'" + text + "' read back").isEqualByComparingTo(value);
        }
    }

    // ---- 004 element expressions -----------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "member", "level", "hierarchy", "dimension" })
    void anElementExpressionIsTypedCompiledClonedAndVisitedAsItsElement(String kind) {
        try (World world = shop()) {
            Member tea = world.member("[Product].[Product].[Tea]");
            Object element;
            Expression node;
            Class<? extends Type> type;
            DataType category;
            String visit;
            switch (kind) {
                case "member" -> { element = tea; node = new MemberExpressionImpl(tea); type = MemberType.class; category = DataType.MEMBER; visit = "member Tea"; }
                case "level" -> { element = tea.getLevel(); node = new LevelExpressionImpl(tea.getLevel()); type = LevelType.class; category = DataType.LEVEL; visit = "level"; }
                case "hierarchy" -> { element = tea.getHierarchy(); node = new HierarchyExpressionImpl(tea.getHierarchy()); type = HierarchyType.class; category = DataType.HIERARCHY; visit = "hierarchy"; }
                default -> { element = tea.getDimension(); node = new DimensionExpressionImpl(tea.getDimension()); type = DimensionType.class; category = DataType.DIMENSION; visit = "dimension"; }
            }

            assertThat(node.getType()).isInstanceOf(type);
            assertThat(node.getCategory()).isEqualTo(category);
            Calc<?> calc = node.accept((ExpressionCompiler) null);
            assertThat(calc).isInstanceOf(ConstantCalc.class);
            assertThat(calc.evaluate(null)).isSameAs(element);
            assertThat(node.toString()).isEqualTo(((OlapElement) element).getUniqueName());

            Expression clone = node.cloneExp();
            assertThat(clone).isNotSameAs(node).hasSameClassAs(node);
            assertThat(clone.accept((ExpressionCompiler) null).evaluate(null)).as("the clone's element").isSameAs(element);

            Recorder recorder = new Recorder();
            assertThat(node.accept((QueryComponentVisitor) recorder)).isEqualTo(visit);
            assertThat(recorder.seen).containsExactly(visit);
        }
    }

    @Test
    void anElementExpressionRefusesNullWithAMessageAndAMemberKeepsItsType() {
        for (Runnable make : List.<Runnable>of(() -> new MemberExpressionImpl(null), () -> new LevelExpressionImpl(null),
                () -> new HierarchyExpressionImpl(null), () -> new DimensionExpressionImpl(null))) {
            Throwable thrown = catchThrowable(make::run);
            assertThat(thrown).isNotNull();
            assertThat(thrown.getMessage()).isNotBlank();
        }
        try (World world = shop()) {
            MemberExpressionImpl tea = new MemberExpressionImpl(world.member("[Product].[Product].[Tea]"));
            assertThat(tea.getType()).as("computed once").isSameAs(tea.getType());
            assertThat(((MemberType) tea.getType()).getMember()).isSameAs(tea.getMember());
        }
    }

    // ---- 005 a resolved call ---------------------------------------------------------------------------------

    /** A function that remembers what it was asked. */
    static final class ProbeDefinition implements FunctionDefinition {
        final FunctionMetaData metaData = FunctionMetaDataR.of(new FunctionOperationAtom("Probe"), "probe", DataType.STRING,
                FunctionParameterR.param(DataType.MEMBER), FunctionParameterR.param(DataType.MEMBER));
        final Calc<?> calc = new ConstantStringCalc(StringType.INSTANCE, "probed");
        final List<Object> compiled = new ArrayList<>();

        @Override
        public FunctionMetaData getFunctionMetaData() {
            return metaData;
        }

        @Override
        public Expression createCall(Validator validator, Expression[] args) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getSignature() {
            return "Probe(<Member>, <Member>)";
        }

        @Override
        public void unparse(Expression[] args, PrintWriter pw) {
            pw.print("Probe[" + args.length + "]");
        }

        @Override
        public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
            compiled.add(call);
            return calc;
        }
    }

    @Test
    void aResolvedCallRefusesNullWithAMessage() {
        ProbeDefinition probe = new ProbeDefinition();
        Expression[] args = {};
        for (Runnable make : List.<Runnable>of(() -> new ResolvedFunCallImpl(null, args, StringType.INSTANCE),
                () -> new ResolvedFunCallImpl(probe, null, StringType.INSTANCE), () -> new ResolvedFunCallImpl(probe, args, null))) {
            Throwable thrown = catchThrowable(make::run);
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(thrown.getMessage()).isNotBlank();
        }
    }

    @Test
    void aResolvedCallTakesItsShapeFromItsFunctionAndWalksItsArgumentsInOrder() {
        try (World world = shop()) {
            ProbeDefinition probe = new ProbeDefinition();
            Member tea = world.member("[Product].[Product].[Tea]");
            Member mug = world.member("[Product].[Product].[Mug]");
            Expression first = new MemberExpressionImpl(tea);
            Expression second = new MemberExpressionImpl(mug);
            ResolvedFunCallImpl call = new ResolvedFunCallImpl(probe, new Expression[] { first, second }, StringType.INSTANCE);

            assertThat(call.getOperationAtom()).isEqualTo(probe.metaData.operationAtom());
            assertThat(call.getCategory()).isEqualTo(DataType.STRING);
            assertThat(call.getType()).isSameAs(StringType.INSTANCE);

            // validation walks the arguments again and keeps the node
            Validator real = parse(world, "1").createValidator();
            List<Object> validated = new ArrayList<>();
            Validator recording = (Validator) Proxy.newProxyInstance(Validator.class.getClassLoader(),
                    new Class<?>[] { Validator.class }, (proxy, method, methodArgs) -> {
                        if (method.getName().equals("validate") && methodArgs.length == 2 && methodArgs[0] instanceof Expression) {
                            validated.add(methodArgs[0]);
                        }
                        try {
                            return method.invoke(real, methodArgs);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
            assertThat(call.accept(recording)).isSameAs(call);
            assertThat(validated).containsExactly(first, second);

            // compile and unparse go to the function
            assertThat(call.accept((ExpressionCompiler) null)).isSameAs(probe.calc);
            assertThat(probe.compiled).containsExactly(call);
            assertThat(unparse(call)).isEqualTo("Probe[2]");
            assertThat(call.toString()).isEqualTo("Probe[2]");

            // a clone copies the arguments, deeply
            ResolvedFunCallImpl clone = call.cloneExp();
            assertThat(clone).isNotSameAs(call);
            assertThat(clone.getFunDef()).isSameAs(probe);
            assertThat(clone.getType()).isSameAs(call.getType());
            assertThat(clone.getArgs()).hasSize(2);
            assertThat(clone.getArg(0)).isNotSameAs(first);
            assertThat(((MemberExpression) clone.getArg(0)).getMember()).isSameAs(tea);
            assertThat(((MemberExpression) clone.getArg(1)).getMember()).isSameAs(mug);

            // the visitor sees the call, then its arguments in order
            Recorder recorder = new Recorder();
            call.accept((QueryComponentVisitor) recorder);
            assertThat(recorder.seen).containsExactly("call 2", "member Tea", "member Mug");
        }
    }

    // ---- 006 the default visitor -----------------------------------------------------------------------------

    @Test
    void everyVisitMethodOfTheDefaultVisitorAnswersNull() {
        MdxVisitorImpl visitor = new MdxVisitorImpl();
        List<Object> answers = new ArrayList<>();
        answers.add(visitor.visitQuery(null));
        answers.add(visitor.visitQueryAxis(null));
        answers.add(visitor.visitFormula(null));
        answers.add(visitor.visitUnresolvedFunCall(null));
        answers.add(visitor.visitResolvedFunCall(null));
        answers.add(visitor.visitId(null));
        answers.add(visitor.visitParameterExpression(null));
        answers.add(visitor.visitDimensionExpression(null));
        answers.add(visitor.visitHierarchyExpression(null));
        answers.add(visitor.visitLevelExpression(null));
        answers.add(visitor.visitMemberExpression(null));
        answers.add(visitor.visitNamedSetExpression(null));
        answers.add(visitor.visitLiteral(null));
        assertThat(answers).hasSize(13).containsOnlyNulls();
        assertThat(QueryComponentVisitor.class.getDeclaredMethods()).as("one answer per visit method").hasSize(14);
    }

    @Test
    void turningOffTheChildrenSkipsThemForTheNextNodeOnly() {
        try (World world = shop()) {
            ProbeDefinition probe = new ProbeDefinition();
            Expression tea = new MemberExpressionImpl(world.member("[Product].[Product].[Tea]"));
            Expression mug = new MemberExpressionImpl(world.member("[Product].[Product].[Mug]"));
            ResolvedFunCallImpl inner = new ResolvedFunCallImpl(probe, new Expression[] { tea, mug }, StringType.INSTANCE);
            ResolvedFunCallImpl outer = new ResolvedFunCallImpl(probe, new Expression[] { inner, mug }, StringType.INSTANCE);

            Recorder byDefault = new Recorder();
            outer.accept((QueryComponentVisitor) byDefault);
            assertThat(byDefault.seen).as("children by default")
                    .containsExactly("call 2", "call 2", "member Tea", "member Mug", "member Mug");

            Recorder once = new Recorder() {
                boolean first = true;

                @Override
                public Object visitResolvedFunCall(ResolvedFunCall call) {
                    if (first) {
                        first = false;
                        turnOffVisitChildren();
                    }
                    return super.visitResolvedFunCall(call);
                }
            };
            outer.accept((QueryComponentVisitor) once);
            assertThat(once.seen).as("the outer call without its children").containsExactly("call 2");
            outer.accept((QueryComponentVisitor) once);
            assertThat(once.seen).as("switched back on by itself")
                    .containsExactly("call 2", "call 2", "call 2", "member Tea", "member Mug", "member Mug");

            MdxVisitorImpl plain = new MdxVisitorImpl();
            plain.turnOffVisitChildren();
            assertThat(plain.visitChildren()).isFalse();
            assertThat(plain.visitChildren()).isTrue();
        }
    }

    @Test
    void nothingImplementsVisitee() throws Exception {
        assertThat(implementersOf(Visitee.class, Visitee.class, ResolvedFunCallImpl.class, CaseTestResolver.class)).isEmpty();
    }

    /** The classes of the modules the anchors come from that implement the interface. */
    static List<String> implementersOf(Class<?> type, Class<?>... anchors) throws Exception {
        List<String> found = new ArrayList<>();
        for (Class<?> anchor : anchors) {
            Path root = Path.of(anchor.getProtectionDomain().getCodeSource().getLocation().toURI());
            List<String> names;
            if (Files.isDirectory(root)) {
                try (Stream<Path> files = Files.walk(root)) {
                    names = files.map(root::relativize).map(p -> p.toString().replace('\\', '/'))
                            .filter(n -> n.endsWith(".class")).toList();
                }
            } else {
                try (JarFile jar = new JarFile(root.toFile())) {
                    names = jar.stream().map(JarEntry::getName).filter(n -> n.endsWith(".class")).toList();
                }
            }
            for (String name : names) {
                if (name.endsWith("module-info.class") || name.endsWith("package-info.class")) {
                    continue;
                }
                String className = name.substring(0, name.length() - ".class".length()).replace('/', '.');
                try {
                    Class<?> candidate = Class.forName(className, false, anchor.getClassLoader());
                    if (candidate != type && type.isAssignableFrom(candidate)) {
                        found.add(className);
                    }
                } catch (Throwable notLoadableHere) {
                    // a class whose optional dependency is missing cannot implement anything we could call
                }
            }
        }
        return found;
    }
}
