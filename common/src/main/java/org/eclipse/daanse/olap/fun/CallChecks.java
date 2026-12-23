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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun;

import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.function.CurrentMemberFunction;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.ParenthesesFunction;
import org.eclipse.daanse.olap.api.function.SetConstructorFunction;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.DimensionExpression;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.LevelExpression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.api.query.component.MemberExpression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.exceptions.ResultStyleException;
import org.eclipse.daanse.olap.query.component.HierarchyExpressionImpl;
import org.eclipse.daanse.olap.util.type.TypeUtil;

/**
 * What a function call is checked for while it is resolved and compiled: the arguments it is given, the hierarchies
 * of two operands, the literal an argument must be, the result style a calc gives, whether a native evaluation fits,
 * and whether a result is worth caching.
 */
public final class CallChecks {

    private CallChecks() {
    }

  public static void checkIterListResultStyles( Calc calc ) {
    switch ( calc.getResultStyle() ) {
      case ITERABLE, LIST, MUTABLE_LIST:
        break;
      default:
        throw ResultStyleException.generateBadType(
          ResultStyle.ITERABLE_LIST_MUTABLELIST,
          calc.getResultStyle() );
    }
  }

  public static void checkListResultStyles( Calc calc ) {
    switch ( calc.getResultStyle() ) {
      case LIST, MUTABLE_LIST:
        break;
      default:
        throw ResultStyleException.generateBadType(
          ResultStyle.LIST_MUTABLELIST,
          calc.getResultStyle() );
    }
  }

  /**
   * Returns an argument whose value is a literal.
 */

  public static String getLiteralArg(
    ResolvedFunCall call,
    int i,
    String defaultValue,
    List<String> allowedValues ) {
    if ( i >= call.getArgCount() ) {
      if ( defaultValue == null ) {
        throw new DaanseEvaluationException("Required argument is missing");
      } else {
        return defaultValue;
      }
    }
    Expression arg = call.getArg( i );
    if ( !( arg instanceof Literal)
      || arg.getCategory() != DataType.SYMBOL) {
      throw new DaanseEvaluationException(new StringBuilder("Expected a symbol, found '").append(arg).append("'").toString());
    }
    String s = (String) ( (Literal) arg ).getValue();
    StringBuilder sb = new StringBuilder( 64 );
    int j=0;
    for ( String allowedValue: allowedValues ) {
      if ( allowedValue.equalsIgnoreCase( s ) ) {
        return allowedValue;
      }
      if ( j > 0 ) {
        sb.append( ", " );
      }
      j++;
      sb.append( allowedValue );
    }
    throw new DaanseEvaluationException(new StringBuilder("Allowed values are: {").append(sb).append("}").toString());
  }

  /**
   * Returns the ordinal of a literal argument. If the argument does not belong to the supplied enumeration, returns
   * -1.
 */
  public static <E extends Enum<E>> E getLiteralArg(
    ResolvedFunCall call,
    int i,
    E defaultValue,
    Class<E> allowedValues ) {
    if ( i >= call.getArgCount() ) {
      if ( defaultValue == null ) {
        throw new DaanseEvaluationException("Required argument is missing");
      } else {
        return defaultValue;
      }
    }
    Expression arg = call.getArg( i );
    if ( !( arg instanceof Literal )
      || arg.getCategory() != DataType.SYMBOL) {
      throw new DaanseEvaluationException(new StringBuilder("Expected a symbol, found '").append(arg).append("'").toString());
    }
    String s = (String) ( (Literal) arg ).getValue();
    for ( E e : allowedValues.getEnumConstants() ) {
      if ( e.name().equalsIgnoreCase( s ) ) {
        return e;
      }
    }
    StringBuilder buf = new StringBuilder( 64 );
    int k = 0;
    for ( E e : allowedValues.getEnumConstants() ) {
      if ( k++ > 0 ) {
        buf.append( ", " );
      }
      buf.append( e.name() );
    }
    throw new DaanseEvaluationException(new StringBuilder("Allowed values are: {").append(buf).append("}").toString());
  }

  /**
   * Throws an error if the expressions don't have the same hierarchy.
   *
   * @throws DaanseEvaluationException if expressions don't have the same hierarchy
 */
  public static void checkCompatible( Expression left, Expression right, FunctionDefinition funDef ) {
    final Type leftType = TypeUtil.stripSetType( left.getType() );
    final Type rightType = TypeUtil.stripSetType( right.getType() );
    if ( !TypeUtil.isUnionCompatible( leftType, rightType ) ) {
      // the definition may be absent (Union passes none); the message names both hierarchies, and the
      // query fails at translation with it instead of a NullPointerException
      throw new DaanseEvaluationException("Expressions must have the same hierarchy: " + hierarchyNames( leftType ) + " beside " + hierarchyNames( rightType ));
    }
  }

  private static String hierarchyNames( Type type ) {
    if ( type instanceof TupleType tuple ) {
      return tuple.getHierarchies().stream().map( h -> h == null ? "?" : h.getUniqueName() )
          .collect( Collectors.joining( ", ", "(", ")" ) );
    }
    return type.getHierarchy() == null ? String.valueOf( type ) : type.getHierarchy().getUniqueName();
  }

  /**
   * Validates the arguments to a function and resolves the function.
   *
   * @param validator Validator used to validate function arguments and resolve the function
   * @param funDef    Function definition, or null to deduce definition from name, syntax and argument types
   * @param args      Arguments to the function
   * @param newArgs   Output parameter for the resolved arguments
   * @param operationAtom      Operation Atom
   * @return resolved function definition
 */
  public static FunctionDefinition resolveFunArgs(
    Validator validator,
    FunctionDefinition funDef,
    Expression[] args,
    Expression[] newArgs,
    OperationAtom operationAtom ) {
    for ( int i = 0; i < args.length; i++ ) {
      newArgs[ i ] = validator.validate( args[ i ], false );
    }
    if ( funDef == null || validator.alwaysResolveFunDef() ) {
      funDef = validator.getDef( newArgs, operationAtom );
    }
    checkNativeCompatible( validator, funDef, newArgs );
    return funDef;
  }

  /**
   * Functions that dynamically return one or more members of the measures dimension prevent us from using native
   * evaluation.
   *
   * @param validator Validator used to validate function arguments and resolve the function
   * @param funDef    Function definition, or null to deduce definition from name, syntax and argument types
   * @param args      Arguments to the function
 */
  private static void checkNativeCompatible(
    Validator validator,
    FunctionDefinition funDef,
    Expression[] args ) {
    // If the first argument to a function is either:
    // 1) the measures dimension or
    // 2) a measures member where the function returns another member or
    //    a set,
    // then these are functions that dynamically return one or more
    // members of the measures dimension.  In that case, we cannot use
    // native cross joins because the functions need to be executed to
    // determine the resultant measures.
    //
    // As a result, we disallow functions like AllMembers applied on the
    // Measures dimension as well as functions like the range operator,
    // siblings, and lag, when the argument is a measure member.
    // However, we do allow functions like isEmpty, rank, and topPercent.
    //
    // Also, the Set and Parentheses functions are ok since they're
    // essentially just containers.
    Query query = validator.getQuery();
    if ( !( funDef instanceof SetConstructorFunction )
      && !( funDef instanceof ParenthesesFunction )
      && query != null
      && query.nativeCrossJoinVirtualCube() ) {
    	DataType[] paramCategories = funDef.getFunctionMetaData().parameterDataTypes();
      // declared parameters can exceed the actual arguments (optional parameters)
      if ( paramCategories.length > 0 && args.length > 0 ) {
        final DataType cat0 = paramCategories[ 0 ];
        final Expression arg0 = args[ 0 ];
        switch ( cat0 ) {
          case DIMENSION, HIERARCHY:
            if ( arg0 instanceof DimensionExpression dimensionExpr
              && dimensionExpr.getDimension().isMeasures()
              && !( funDef instanceof CurrentMemberFunction ) ) {
              query.setVirtualCubeNonNativeCrossJoin();
            }
            break;
          case MEMBER:
            if ( arg0 instanceof MemberExpression memberExpr
              && memberExpr.getMember().isMeasure()
              && isMemberOrSet( funDef.getFunctionMetaData().returnCategory() ) ) {
              query.setVirtualCubeNonNativeCrossJoin();
            }
            break;
        }
      }
    }
  }

  private static boolean isMemberOrSet( DataType category ) {
    return category == DataType.MEMBER || category == DataType.SET;
  }

  public static boolean worthCaching( Expression exp ) {
    // Literal is not worth caching.
    if ( exp instanceof Literal ) {
      return false;
    }
    // Member, hierarchy, level, or dimension expression is not worth
    // caching.
    if ( exp instanceof MemberExpression
      || exp instanceof LevelExpression
      || exp instanceof HierarchyExpressionImpl
      || exp instanceof DimensionExpression) {
      return false;
    }
    if ( exp instanceof ResolvedFunCall call && call.getFunDef() instanceof SetConstructorFunction) {
      // A set of literals is not worth caching.
      for ( Expression setArg : call.getArgs() ) {
          if ( worthCaching( setArg ) ) {
            return true;
          }
      }
      return false;
    }
    return true;
  }
}
