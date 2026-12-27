/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2021 Hitachi Vantara..  All rights reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.evaluator;

import java.util.IdentityHashMap;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.fun.FollowedMembers;
import org.eclipse.daanse.olap.fun.SharedRows;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.compiler.ParameterSlot;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.common.SolveOrderMode;
import org.eclipse.daanse.olap.common.Util;

/**
 * Context at the root of a tree of evaluators.
 *
 *
 * Contains the context that does not change as evaluation context is pushed/popped.
 *
 * @author jhyde
 * @since Nov 11, 2008
 */
public abstract class EvaluatorRoot {
  final Map<Object, Object> expResultCache = new HashMap<>();
  final Map<Object, Object> tmpExpResultCache = new HashMap<>();
  protected final Cube cube;
  protected final Connection connection;
  protected final CatalogReader schemaReader;
  final Map<CompiledExpKey, Calc> compiledExps = new HashMap<>();
  public final Statement statement;
  protected final Query query;
  private final LocalDateTime queryStartTime;

  public int expResultCacheHitCount;
  public int expResultCacheMissCount;

  /**
   * Default members of each hierarchy, from the schema reader's perspective. Finding the default member is moderately
   * expensive, but happens very often.
   */
  public final CalculableMember[] defaultMembers;
  final int[] nonAllPositions;
  int nonAllPositionCount;

  SolveOrderMode solveOrderMode;
  /** The ordinals of the cube's hierarchies whose members say how they roll up (unary operators, custom rollups). */
  final int[] operatorHierarchies;
  /** Whether the query's cube has a script that changes cells. */
  final boolean scripted;
  /** Whether a measure of the cube reaches a dimension only above some of its levels. */
  final boolean coarse;
  /** The script bound for this query, on first use. */
  private CellScript cellScript;
  /** Shared rows of the hierarchies of a dimension, asked by the script's cells. */
  private SharedRows sharedRows;

  /** The custom rollup formulas compiled so far in this query, by their text. */
  final Map<String, Calc<?>> customRollups = new HashMap<>();

  final Set<Expression> activeNativeExpansions = new HashSet<>();

  /** The members CurrentMember follows from a sister hierarchy of its dimension, read once per query. */
  public final FollowedMembers followedMembers = new FollowedMembers();

  /** The row context of the query (Evaluator.rowContext), set once the slicer and the subcube are known. */
  Map<Dimension, Set<List<Member>>> rowContext = Map.of();

  public void rowContext( Map<Dimension, Set<List<Member>>> context ) {
    this.rowContext = context == null ? Map.of() : context;
  }

  /**
   * The size of the command stack at which we will next check for recursion.
   */
  int recursionCheckCommandCount;
  public final Execution execution;

  /** The dependency check this query runs under, or null; a mode of the root, so the art keeps its evaluator. */
  private DependencyCheck dependencyCheck;


  /** Whether setting a member overwrites the related hierarchies of its dimension ({@code attributeOverwrite}). */
  final boolean attributeOverwrite;

  /** Per member and level: the one member of the level it shares rows with, or {@link #NONE_DETERMINED}. */
  private final Map<Member, Map<Level, Object>> determined = new HashMap<>();

  private static final Object NONE_DETERMINED = new Object();

  /**
   * Creates a EvaluatorRoot.
   *
   * @param statement
   *          statement
   * @deprecated
   */
  @Deprecated
public EvaluatorRoot( Statement statement ) {
    this( statement, null );
  }

  public EvaluatorRoot( Execution execution ) {
    this( execution.getDaanseStatement(), execution );
  }

  private EvaluatorRoot( Statement statement, Execution execution ) {
    this.execution = execution;
    this.statement = statement;
    this.query = statement.getQuery();
    this.cube = query.getCube();
    this.connection = statement.getDaanseConnection();
    this.solveOrderMode =
        Util.lookup( SolveOrderMode.class, connection.getContext()
                .getConfig().solveOrderMode()
                .toUpperCase(),
            SolveOrderMode.ABSOLUTE );
    this.schemaReader = query.getCatalogReader( true );
    this.scripted = cube instanceof ScriptedCube scriptedCube && !scriptedCube.script().isEmpty();
    this.coarse = cube.getMeasures().stream()
        .anyMatch( m -> m instanceof Measure measure && !measure.reachesEveryLevel() );
    this.operatorHierarchies = cube.getHierarchies().stream().filter( Hierarchy::rollsUpByMembers )
        .mapToInt( Hierarchy::getOrdinalInCube ).toArray();
    this.queryStartTime = LocalDateTime.now( connection.getContext().clock() );
    this.attributeOverwrite = connection.getContext().getConfig().attributeOverwrite();
    List<CalculableMember> list = new ArrayList<>();
    nonAllPositions = new int[cube.getHierarchies().size()];
    nonAllPositionCount = 0;
    for ( Hierarchy hierarchy : cube.getHierarchies() ) {
      CalculableMember defaultMember = (CalculableMember) schemaReader.getHierarchyDefaultMember( hierarchy );
      assert defaultMember != null;

      // A writeback scenario replaces the default member of its own hierarchy. Which
      // hierarchy that is, and what member stands for the scenario, only the provider
      // knows, so it is asked rather than detected here.
      CalculableMember scenarioMember = scenarioMemberFor( hierarchy );
      if ( scenarioMember != null ) {
        defaultMember = scenarioMember;
      }

      // The relational provider rewrites the unique name of a default member here, to
      // reflect how the hierarchy is joined into the cube. That is a naming decision of
      // the provider, so it is made by the provider.
      nameDefaultMember( cube, hierarchy, defaultMember );

      list.add( defaultMember );
      if ( !defaultMember.isAll() ) {
        nonAllPositions[nonAllPositionCount] = hierarchy.getOrdinalInCube();
        nonAllPositionCount++;
      }
    }
    this.defaultMembers = list.toArray( new CalculableMember[list.size()] );

    this.recursionCheckCommandCount = ( defaultMembers.length << 4 );
  }

  /**
   * Implements a cheap-and-cheerful mapping from expressions to compiled expressions.
   *
   *
   * TODO: Save compiled expressions somewhere better.
   *
   * @param exp
   *          Expression
   * @param scalar
   *          Whether expression is scalar
   * @param resultStyle
   *          Preferred result style; if null, use query's default result style; ignored if expression is scalar
   * @return compiled expression
   */
  /** The cube's script bound for this query, at the evaluator that asks first. */
  final CellScript cellScript( EvaluatorImpl evaluator ) {
    if ( cellScript == null ) {
      cellScript = CellScript.bind( ( (ScriptedCube) cube ).script(), evaluator );
    }
    return cellScript;
  }

  /** Whether the script's conditions held, once asked with their cells loaded. */
  private final Map<Object, Boolean> conditions = new IdentityHashMap<>();

  final Boolean conditionHolds( Object condition ) {
    return conditions.get( condition );
  }

  final void conditionHolds( Object condition, Boolean holds ) {
    conditions.put( condition, holds );
  }

  /** The shared rows of this query, read through the evaluator that asks first. */
  final SharedRows sharedRows( EvaluatorImpl evaluator ) {
    if ( sharedRows == null ) {
      sharedRows = new SharedRows( evaluator );
    }
    return sharedRows;
  }

  public final Calc getCompiled( Expression exp, boolean scalar, ResultStyle resultStyle ) {
    CompiledExpKey key = new CompiledExpKey( exp, scalar, resultStyle );
    Calc calc = compiledExps.get( key );
    if ( calc == null ) {
      calc = statement.getQuery().compileExpression( exp, scalar, resultStyle );
      compiledExps.put( key, calc );
    }
    return calc;
  }

  /** Per dimension, each attribute and the attributes coarser than it ({@link #coarserOrSame}). */
  private final Map<Dimension, Map<Object, Set<Object>>> coarser =
      new HashMap<>();

  /**
   * Whether the attribute of {@code level} is the one of {@code than} or coarser than it, as Analysis Services relates
   * attributes ({@link Level#attribute()}): above it in some hierarchy of the
   * dimension, or above an attribute above it. Related is what the hierarchies declare, not what the rows happen to
   * share: Analysis Services leaves the calendar quarter where a formula sets the fiscal year, though each calendar
   * quarter lies in one fiscal year, and sends it to All where the formula sets the calendar year.
   */
  final boolean coarserOrSame( Level level,
      Level than ) {
    final Object attribute = level.attribute();
    final Object finer = than.attribute();
    if ( attribute.equals( finer ) ) {
      return true;
    }
    final Set<Object> above =
        coarser.computeIfAbsent( than.getHierarchy().getDimension(), EvaluatorRoot::coarserAttributes ).get( finer );
    return above != null && above.contains( attribute );
  }

  /** Each attribute of the dimension and every attribute above it in a hierarchy, closed over the hierarchies. */
  private static Map<Object, Set<Object>> coarserAttributes(
      Dimension dimension ) {
    final Map<Object, Set<Object>> above = new HashMap<>();
    for ( final Hierarchy hierarchy : dimension.getHierarchies() ) {
      final List<Object> attributes = new ArrayList<>();
      for ( final Level level : hierarchy.getLevels() ) {
        if ( level.isAll() ) {
          continue;
        }
        final Object attribute = level.attribute();
        above.computeIfAbsent( attribute, k -> new HashSet<>() ).addAll( attributes );
        attributes.add( attribute );
      }
    }
    // closed: an attribute above one above it is above it too (the month under the quarter under the year)
    boolean grew = true;
    while ( grew ) {
      grew = false;
      for ( final Set<Object> set : above.values() ) {
        for ( final Object a : List.copyOf( set ) ) {
          final Set<Object> further = above.get( a );
          if ( further != null && set.addAll( further ) ) {
            grew = true;
          }
        }
      }
    }
    return above;
  }

  /**
   * Just a simple key of Exp/scalar/resultStyle, used for keeping compiled expressions. Previous to the introduction of
   * this class, the key was a list constructed as Arrays.asList(exp, scalar, resultStyle) and having poorer performance
   * on equals, hashCode, and construction.
   */
  private static class CompiledExpKey {
    private final Expression exp;
    private final boolean scalar;
    private final ResultStyle resultStyle;
    private int hashCode = Integer.MIN_VALUE;

    private CompiledExpKey( Expression exp, boolean scalar, ResultStyle resultStyle ) {
      this.exp = exp;
      this.scalar = scalar;
      this.resultStyle = resultStyle;
    }

    @Override
	public boolean equals( Object other ) {
      if ( this == other ) {
        return true;
      }
      if ( !( other instanceof CompiledExpKey otherKey ) ) {
        return false;
      }
      return this.scalar == otherKey.scalar && this.resultStyle == otherKey.resultStyle && this.exp.equals(
          otherKey.exp );
    }

    @Override
	public int hashCode() {
      if ( hashCode != Integer.MIN_VALUE ) {
        return hashCode;
      } else {
        int hash = 0;
        hash = Util.hash( hash, scalar );
        hash = Util.hash( hash, resultStyle );
        this.hashCode = Util.hash( hash, exp );
      }
      return this.hashCode;
    }
  }

  /**
   * Evaluates a named set.
   *
   *
   * The default implementation refuses with an {@link OlapRuntimeException}.
   *
   * @param namedSet
   *          Named set
   * @param create
   *          Whether to create named set evaluator if not found
   */
  protected Evaluator.NamedSetEvaluator evaluateNamedSet( NamedSet namedSet, boolean create ) {
    throw new OlapRuntimeException( "Named sets are not supported by this provider: " + namedSet.getName() );
  }

  /**
   * Evaluates a named set represented by an expression.
   *
   *
   * The default implementation throws {@link UnsupportedOperationException}.
   *
   * @param exp
   *          Expression
   * @param create
   *          Whether to create named set evaluator if not found
   */
  protected Evaluator.SetEvaluator evaluateSet( Expression exp, boolean create ) {
    throw new UnsupportedOperationException();
  }

  /**
   * Returns the value of a parameter, evaluating its default expression if necessary.
   *
   *
   * The default implementation throws {@link UnsupportedOperationException}.
   */
  public Object getParameterValue( ParameterSlot slot ) {
    throw new UnsupportedOperationException();
  }

  /**
   * Puts result in cache.
   *
   * @param key
   *          key
   * @param result
   *          value to be cached
   * @param isValidResult
   *          indicate if this result is valid
   */
  /** How often a named set was read while it was being evaluated, an answer from its empty stand-in each time. */
  private int selfReadNamedSets;

  /**
   * A named set was read while it was being evaluated: whoever read it got the empty stand-in, so what it computed
   * holds only until the set is there -- as a result computed over cells not yet loaded.
   */
  public final void namedSetReadWhileEvaluated() {
    selfReadNamedSets++;
  }

  /** How often a named set was read while it was being evaluated, for a cached result to compare before and after. */
  public final int selfReadNamedSets() {
    return selfReadNamedSets;
  }

  public final void putCacheResult( Object key, Object result, boolean isValidResult ) {
    if ( isValidResult ) {
      expResultCache.put( key, result );
    } else {
      tmpExpResultCache.put( key, result );
    }
  }

  /**
   * Gets result from cache.
   *
   * @param key
   *          cache key
   * @return cached expression
   */
  public final Object getCacheResult( Object key ) {
    Object result = expResultCache.get( key );
    if ( result == null ) {
      result = tmpExpResultCache.get( key );
    }
    if ( result == null ) {
      expResultCacheMissCount++;
    } else {
      expResultCacheHitCount++;
    }
    return result;
  }

  /**
   * Clears the expression result cache.
   *
   * @param clearValidResult
   *          whether to clear valid expression results
   */
  public final void clearResultCache( boolean clearValidResult ) {
    if ( clearValidResult ) {
      expResultCache.clear();
    }
    tmpExpResultCache.clear();
  }

  /**
   * Get query start time.
   *
   * @return the query start time
   */
  /** The dependency check this query runs under, or null when it is not being checked. */
  /**
   * The one member of the level that shares rows with the member, or null when none or several do: what the member
   * determines on that level (FQ1 2012 determines F2012; F2012 determines no quarter).
   */
  final Member determinedBy( EvaluatorImpl evaluator, Member member, Level level ) {
    final Map<Level, Object> byLevel =
        determined.computeIfAbsent( member, k -> new HashMap<>() );
    Object found = byLevel.get( level );
    if ( found == null ) {
      found = NONE_DETERMINED;
      int together = 0;
      for ( final Member candidate : evaluator.getCatalogReader().getLevelMembers( level, false ) ) {
        // the candidate first: one read of the level's rows filtered to the member, then each candidate looked up
        if ( sharedRows( evaluator ).standTogether( candidate, member ) ) {
          found = candidate;
          if ( ++together > 1 ) {
            found = NONE_DETERMINED;
            break;
          }
        }
      }
      byLevel.put( level, found );
    }
    return found == NONE_DETERMINED ? null : (Member) found;
  }

  public DependencyCheck dependencyCheck() {
    return dependencyCheck;
  }

  /** Switches the dependency check on for this query ({@code testExpDependencies}); null switches it off. */
  public void dependencyCheck( DependencyCheck check ) {
    this.dependencyCheck = check;
  }

  public LocalDateTime getQueryStartTime() {
    return queryStartTime;
  }

  // ---- what only a provider can answer ------------------------------------

  /**
   * The member that stands for the active writeback scenario on {@code hierarchy}, or
   * {@code null} when this hierarchy carries no scenario. A provider without writeback
   * always answers {@code null}.
   */
  protected CalculableMember scenarioMemberFor( Hierarchy hierarchy ) {
    return null;
  }

  /**
   * Lets the provider settle the unique name of a hierarchy's default member, which may
   * depend on how that hierarchy is joined into the cube. Does nothing by default.
   */
  protected void nameDefaultMember( Cube cube, Hierarchy hierarchy, CalculableMember defaultMember ) {
    // nothing to settle unless a provider says otherwise
  }


  // ---- the seam to the result being built ---------------------------------

  /**
   * The evaluator the slicer axis established, against which set expressions outside the
   * current cell are evaluated.
   */
  public abstract EvaluatorImpl slicerEvaluator();

  /**
   * Evaluates a compiled expression, in the slicer context and optionally under a further
   * context evaluator. The result under construction owns this, because it is what decides
   * whether a value is final or has to be computed again after a load.
   */
  public abstract Object evaluateExpression( Calc<?> calc,
      EvaluatorImpl slicerEvaluator, Evaluator contextEvaluator );


    /**
     * The tuples of axis n of the running query, for {@code Axis(n)}; only an evaluation inside a result has axes.
     *
     * @param n the axis, 0 for COLUMNS
     * @param evaluator the evaluator that asks
     * @return the tuples of that axis
     */
    public TupleList axis(int n, Evaluator evaluator) {
        throw new OlapRuntimeException("Axis(" + n + ") is used outside a query that has axes");
    }
}
