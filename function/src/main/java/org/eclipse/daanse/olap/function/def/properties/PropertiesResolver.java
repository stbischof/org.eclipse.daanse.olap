/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.properties;

import static org.eclipse.daanse.olap.function.core.FunctionParameterR.param;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.function.FunctionResolutionResult;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.resolver.FunctionResolutionResultR;
import org.osgi.service.component.annotations.Component;

/**
 * Resolves calls to the PROPERTIES MDX function.
 */
@Component(service = FunctionResolver.class)
public class PropertiesResolver  implements FunctionResolver {


        private boolean matches(
            Expression[] args,
            FunctionParameterR[] parameterTypes,
            Validator validator,
            List<Conversion> conversions)
        {
            if (parameterTypes.length != args.length) {
                return false;
            }
            for (int i = 0; i < args.length; i++) {
                if (!validator.canConvert(
                        i, args[i], parameterTypes[i].dataType(), conversions))
                {
                    return false;
                }
            }
            return true;
        }

        @Override
        public Optional<FunctionResolutionResult> resolve(
            Expression[] args,
            Validator validator)
        {
            List<Conversion> conversions = new ArrayList<>();
            if (args.length == 3) {
                if (!matches(args, PropertiesFunDef.TYPED_PARAMETER_TYPES, validator, conversions)
                        || !(args[2] instanceof Literal<?> flag)
                        || !"TYPED".equalsIgnoreCase(String.valueOf(flag.getValue()))) {
                    return Optional.empty();
                }
                return Optional.of(FunctionResolutionResultR.of(new PropertiesFunDef(
                    deducePropertyCategory(args[0], args[1]), true), conversions));
            }
            if (!matches(args, PropertiesFunDef.PARAMETER_TYPES, validator, conversions)) {
                return Optional.empty();
            }
            DataType returnType = deducePropertyCategory(args[0], args[1]);


            return Optional.of(FunctionResolutionResultR.of(new PropertiesFunDef(
                returnType), conversions).boundTo(args));
        }

        /**
         * Deduces the category of a property. This is possible only if the
         * name is a string literal, and the member's hierarchy is unambigous.
         * If the type cannot be deduced, returns {@link DataType#VALUE}.
         *
         * @param memberExp Expression for the member
         * @param propertyNameExp Expression for the name of the property
         * @return Category of the property
         */
        private DataType deducePropertyCategory(
            Expression memberExp,
            Expression propertyNameExp)
        {
            if (!(propertyNameExp instanceof Literal)) {
                return DataType.VALUE;
            }
            String propertyName =
                (String) ((Literal<?>) propertyNameExp).getValue();
            if (propertyName == null) {
                // no name to look up; the call is diagnosed when it runs
                return DataType.VALUE;
            }
            Hierarchy hierarchy = memberExp.getType().getHierarchy();
            if (hierarchy == null) {
                return DataType.VALUE;
            }
            List<? extends Level> levels = hierarchy.getLevels();
            Property property = Util.lookupProperty(
                levels.getLast(), propertyName);
            if (property == null) {
                // we'll likely get a runtime error
                return DataType.VALUE;
            } else {
                switch (property.getType()) {
                case TYPE_BOOLEAN:
                    return DataType.LOGICAL;
                case TYPE_NUMERIC:
                case TYPE_INTEGER:
                case TYPE_LONG:
                    return DataType.NUMERIC;
                case TYPE_STRING:
                    return DataType.STRING;
                case TYPE_DATE:
                case TYPE_TIME:
                case TYPE_TIMESTAMP:
                    return DataType.DATE_TIME;
                case TYPE_OTHER:
                    // a property of no fixed type, as MEMBER_VALUE (the value column's type, else the name) or a
                    // part of the key (KEY0..KEYn): its type cannot be deduced and is known per member, which is VALUE
                    return DataType.VALUE;
                default:
                    throw Util.badValue(property.getType());
                }
            }
        }

        @Override
        public List<String> getReservedWords() {
            return PropertiesFunDef.RESERVED_WORDS;
        }

        @Override
        public boolean requiresScalarExpressionOnArgument(int k) {
            return true;
        }

        @Override
        public OperationAtom getFunctionAtom() {
            return PropertiesFunDef.functionAtom;
        }

        private static final List<FunctionMetaData> REPRESENTATIVE_METADATAS = List.of(
            FunctionMetaDataR.of(PropertiesFunDef.functionAtom, "Returns the value of a member property.",
                DataType.VALUE,
                param(DataType.MEMBER).describedAs("Member"),
                param(DataType.STRING, "Property_Name").describedAs("Property Name"))
                    .withTextKey("Member.Properties.Function").caption("Member.Properties Function"),
            FunctionMetaDataR.of(PropertiesFunDef.functionAtom, "Returns the value of a member property in its own type.",
                DataType.VALUE,
                param(DataType.MEMBER).describedAs("Member"),
                param(DataType.STRING, "Property_Name").describedAs("Property Name"),
                new FunctionParameterR(DataType.SYMBOL, "Flag", Optional.of(PropertiesFunDef.RESERVED_WORDS))
                    .describedAs("TYPED"))
                    .withTextKey("Member.Properties.Typed.Function").caption("Member.Properties Function"));

        @Override
        public List<FunctionMetaData> getRepresentativeFunctionMetaDatas() {
            return REPRESENTATIVE_METADATAS;
        }

    }
