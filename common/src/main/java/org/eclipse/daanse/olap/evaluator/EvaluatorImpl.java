/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 2001-2005 Julian Hyde
 * Copyright (C) 2005-2021 Hitachi Vantara and others
 * Copyright (C) 2021 Sergei Semenkov
 * All Rights Reserved.
 *
 * jhyde, 10 August, 2001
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

import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.LeafWise;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.api.result.CellReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;

import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.api.cache.ExpCacheDescriptor;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ParameterSlot;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.QueryTiming;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.ErrorValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.common.Lcids;
import org.eclipse.daanse.olap.common.SolveOrderMode;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;
import org.eclipse.daanse.olap.util.format.Format;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
/**
 * EvaluatorImpl evaluates expressions in a dimensional environment.
 *
 * 
 * The context contains a member (which may be the default member) for every dimension in the current cube. Certain
 * operations, such as evaluating a calculated member or a tuple, change the current context.
 *
 * 
 * There are two ways of preserving context.
 *
 * 
 * First, the {@link #push} method creates a verbatim copy of the evaluator. Use that copy for computations, and any
 * changes of state will be made only to the copy.
 *
 * 
 * Second, the {@link #savepoint()} method tells the evaluator to create a checkpoint of its state, and returns an
 * {@code int} value that can later be passed to {@link #restore(int)}.
 *
 * 
 * The {@code savepoint} method is recommended for most purposes, because the initial checkpoint is extremely cheap.
 * Each call that modifies state (such as {@link org.eclipse.daanse.olap.api.evaluator.Evaluator#setContext(org.eclipse.daanse.olap.api.element.Member)}) creates, at
 * a modest cost, an entry on an internal command stack.
 *
 * 
 * One occasion that you would use {@code push} is when creating an iterator, and the iterator needs its own evaluator
 * context, even if the code that created the iterator later reverts the context. In this case, the iterator's
 * constructor should call {@code push}.
 *
 * Developers note
 *
 * 
 * Many of the methods in this class are performance-critical. Where possible they are declared 'final' so that the JVM
 * can optimize calls to these methods. If future functionality requires it, the 'final' modifier can be removed and
 * these methods can be overridden.
 *
 * @author jhyde
 * @since 10 August, 2001
 */
public class EvaluatorImpl implements Evaluator {
  private static final Logger LOGGER = LoggerFactory.getLogger( EvaluatorImpl.class );

  /**
   * Dummy value to represent null results in the expression cache.
 */
  private static final Object nullResult = new Object();
    public static final String NULL_MEMBER_IN = "null member in ";

  private final CalculableMember[] currentMembers;
  private final EvaluatorImpl parent;
  protected CellReader cellReader;
  private final int ancestorCommandCount;

  private Member expandingMember;
  private boolean firstExpanding;
  private boolean nonEmpty;
  public final EvaluatorRoot root;

  private int iterationLength;
  private boolean evalAxes;
  /** Whether member reads narrow by the row context: set while an axis or a named set is evaluated. */
  private boolean narrowsByRows;

  private final Calculation[] calculations;
  private int calculationCount;

  /**
   * List of lists of tuples or members, rarely used, but overrides the ordinary dimensional context if set when a cell
   * value comes to be evaluated.
 */
  protected final List<List<List<Member>>> aggregationLists;

  private final List<Member> slicerMembers;
  private final Map<Hierarchy, Set<Member>> slicerMembersByHierarchy;

  // slicer tuples and extra info
  private TupleList slicerTuples;

  private boolean nativeEnabled;
  private Member[] nonAllMembers;
  private int commandCount;
  private Object[] commands;

  /**
   * Set of expressions actively being expanded. Prevents infinite cycle of expansions.
   *
   * @return Mutable set of expressions being expanded
 */
  public Set<Expression> getActiveNativeExpansions() {
    return root.activeNativeExpansions;
  }

  /**
   * States of the finite state machine for determining the max solve order for the "scoped" behavior.
 */
  private enum ScopedMaxSolveOrderFinderState {
    START, AGG_SCOPE, CUBE_SCOPE, QUERY_SCOPE
  }

  /**
   * Creates a non-root evaluator.
   *
   * @param root
   *          Root context for stack of evaluators (contains information which does not change during the evaluation)
   * @param parent
   *          Parent evaluator, not null
   * @param aggregationList
   *          List of tuples to add to aggregation context, or null
 */
  protected EvaluatorImpl( EvaluatorRoot root, EvaluatorImpl parent, List<List<Member>> aggregationList ) {
    this.iterationLength = 1;
    this.root = root;
    assert parent != null;
    this.parent = parent;

    ancestorCommandCount = parent.ancestorCommandCount + parent.commandCount;
    nonEmpty = parent.nonEmpty;
    inFormula = parent.inFormula;
    quietDimension = parent.quietDimension;
    passLimit = parent.passLimit;
    nativeEnabled = parent.nativeEnabled;
    evalAxes = parent.evalAxes;
    narrowsByRows = parent.narrowsByRows;
    cellReader = parent.cellReader;
    currentMembers = parent.currentMembers.clone();
    calculations = parent.calculations.clone();
    calculationCount = parent.calculationCount;
    slicerMembers = new ArrayList<>( parent.slicerMembers );
    slicerMembersByHierarchy = new HashMap<>( parent.slicerMembersByHierarchy );
    slicerTuples = parent.slicerTuples;
    expandingMember = parent.expandingMember;

    commands = new Object[10];
    commands[0] = Command.SAVEPOINT; // sentinel
    commandCount = 1;

    // Build aggregationLists, combining parent's aggregationLists (if not
    // null) and the new aggregation list (if any).
    List<List<List<Member>>> aggregationListsInner = null;
    if ( parent.aggregationLists != null ) {
      aggregationListsInner = new ArrayList<>( parent.aggregationLists );
    }

    if ( aggregationList != null ) {
      if ( aggregationListsInner == null ) {
        aggregationListsInner = new ArrayList<>();
      }
      aggregationListsInner.add( aggregationList );
      List<Member> tuple = aggregationList.get( 0 );
      for ( Member member : tuple ) {
        walkTo( member.getHierarchy().getAllMember() );
      }
    }
    this.aggregationLists =
        aggregationListsInner == null ? Collections.<List<List<Member>>> emptyList() : Collections.unmodifiableList(
            aggregationListsInner );
  }

  /**
   * Creates a root evaluator.
   *
   * @param root
   *          Shared context between this evaluator and its children
 */
  public EvaluatorImpl( EvaluatorRoot root ) {
    this.iterationLength = 1;
    this.root = root;
    this.parent = null;
    ancestorCommandCount = 0;
    nonEmpty = false;
    nativeEnabled =
        root.connection.getContext().getConfig().enableNativeNonEmpty()
        || root.connection.getContext().getConfig().enableNativeCrossJoin();
    evalAxes = false;
    cellReader = null;
    currentMembers = root.defaultMembers.clone();
    calculations = new Calculation[currentMembers.length];
    calculationCount = 0;
    slicerMembers = new ArrayList<>();
    slicerMembersByHierarchy = new HashMap<>();
    aggregationLists = null;

    commands = new Object[10];
    commands[0] = Command.SAVEPOINT; // sentinel
    commandCount = 1;

    for ( CalculableMember member : currentMembers ) {
      if ( member.isEvaluated() ) {
        addCalculation( member, true );
      }
    }

    // we expect client to set CellReader
  }

  /**
   * Creates an evaluator over a root a provider supplies.
   *
   * <p>The root is where the provider says how a cell is read, what the slicer evaluator
   * is and whether the result is still owed values, so there is no evaluator without one.
   */
  public static Evaluator create( EvaluatorRoot root ) {
    return new EvaluatorImpl( root );
  }

  @Override
public Cube getMeasureCube() {
    final CalculableMember measure = currentMembers[0];
    if ( measure instanceof StoredMeasure rolapStoredMeasure) {
      return rolapStoredMeasure.getCube();
    }
    return null;
  }

  @Override
public boolean mightReturnNullForUnrelatedDimension() {
    if ( !this.getCube().getCatalog().getInternalConnection().getContext()
            .getConfig().ignoreMeasureForNonJoiningDimension() ) {
      return false;
    }
    // a cell can only be empty for an unrelated dimension where some measure misses some dimension
    return getCube().hasMeasuresOfPartialReach();
  }

  @Override
public boolean needToReturnNullForUnrelatedDimension( Member[] members ) {
    assert mightReturnNullForUnrelatedDimension() : "Should not even call this method if nulls are impossible";
    // The measure says what it reaches; the cube in context says whether what it does not reach is left
    // standing. Both are asked of the thing that knows, so a catalog that groups its measures some other
    // way than by cube answers them too.
    if ( !( currentMembers[0] instanceof Measure measure ) ) {
      return false;
    }
    if ( getCube().unrelatedDimensionsStayFor( measure ) ) {
      return false;
    }
    return !measure.dimensionsNotReached( members ).isEmpty();
  }

  @Override
public boolean nativeEnabled() {
    return nativeEnabled;
  }

public EvaluatorRoot getRoot() {
	return root;
}
  @Override
public boolean currentIsEmpty() {
    // If a cell evaluates to null, it is always deemed empty.
    Object o = evaluateCurrent();
    if ( NullSemantics.isNull( o ) ) {
      return true;
    }
    // Without something that counts the facts behind the measure, nobody can tell an empty cell from one
    // that works out to zero - and a measure that is worked out from a formula counts nothing at all.
    Optional<Member> counted = currentMembers[0] instanceof Measure measure ? measure.factCount()
        : Optional.empty();
    if ( counted.isEmpty() ) {
      return false;
    }
    // For other cell values (e.g. zero), the cell is deemed empty if nothing was counted behind it.
    final int savepoint = savepoint();
    try {
      setContext( counted.get() );
      o = evaluateCurrent();
    } finally {
      restore( savepoint );
    }
    return o == null || ( o instanceof Number number && number.intValue() == 0 );
  }

  @Override
public Member getPreviousContext( Hierarchy hierarchy ) {
    // the loop walks the parents, so it must read each parent's own commands: reading this
    // evaluator's commands for every parent found nothing above a fresh push
    for ( EvaluatorImpl e = this; e != null; e = e.parent ) {
      for ( int i = e.commandCount - 1; i > 0; ) {
        Command command = (Command) e.commands[i];
        if ( command == Command.SET_CONTEXT ) {
          return (Member) e.commands[i - 2];
        }
        i -= command.width;
      }
    }
    return null;
  }

  @Override
public final QueryTiming getTiming() {
    return root.execution.getQueryTiming();
  }

  @Override
public final int savepoint() {
    final int commandCount1 = commandCount;
    if ( commands[commandCount - 1] == Command.SAVEPOINT ) {
      // Already at a save point; no need to create another.
      return commandCount1;
    }

    // enough room for CHECKSUM command, if asserts happen to be enabled
    ensureCommandCapacity( commandCount + 3 );
    commands[commandCount++] = Command.SAVEPOINT;
    // noinspection AssertWithSideEffects
    return commandCount1;
  }

  @Override
public final void setNativeEnabled( boolean nativeEnabled ) {
    if ( nativeEnabled != this.nativeEnabled ) {
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = this.nativeEnabled;
      commands[commandCount++] = Command.SET_NATIVE_ENABLED;
      this.nativeEnabled = nativeEnabled;
    }
  }

  protected final Logger getLogger() {
    return LOGGER;
  }

  @Override
public final Member[] getMembers() {
    return currentMembers;
  }

  @Override
public final Member[] getNonAllMembers() {
    if ( nonAllMembers == null ) {
      nonAllMembers = new CalculableMember[root.nonAllPositionCount];
      for ( int i = 0; i < root.nonAllPositionCount; i++ ) {
        int nonAllPosition = root.nonAllPositions[i];
        nonAllMembers[i] = currentMembers[nonAllPosition];
      }
    }
    return nonAllMembers;
  }

  public final List<List<List<Member>>> getAggregationLists() {
    return aggregationLists;
  }

  public final void setCellReader( CellReader cellReader ) {
    if ( cellReader != this.cellReader ) {
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = this.cellReader;
      commands[commandCount++] = Command.SET_CELL_READER;
      this.cellReader = cellReader;
    }
  }

  @Override
public Cube getCube() {
    return root.cube;
  }

  @Override
public final Query getQuery() {
    return root.query;
  }

  @Override
public final CatalogReader getCatalogReader() {
    return root.schemaReader;
  }

  @Override
public LocalDateTime getQueryStartTime() {
    return root.getQueryStartTime();
  }

  @Override
public EvaluatorImpl push() {
    return pushClone( null );
  }

  private void ensureCommandCapacity( int minCapacity ) {
    if ( minCapacity > commands.length ) {
      int newCapacity = commands.length * 2;
      if ( newCapacity < minCapacity ) {
        newCapacity = minCapacity;
      }
      commands = Arrays.copyOf( commands, newCapacity );
    }
  }

  /**
   * Adds a command to the stack that ensures that the state after restoring is the same as the current state.
   *
   * 
   * Returns true so that can conveniently be called from 'assert'.
   *
   * @return true
 */
  private boolean addChecksumStateCommand() {
    // assume that caller has checked that command array is large enough
    commands[commandCount++] = checksumState();
    commands[commandCount++] = Command.CHECKSUM;
    return true;
  }

  /**
   * Creates a clone of the current validator.
   *
   * @param aggregationList
   *          List of tuples to add to aggregation context, or null
 */
  protected EvaluatorImpl pushClone(List<List<Member>> aggregationList ) {
    root.execution.checkCancelOrTimeout();
    return new EvaluatorImpl( root, this, aggregationList );
  }

  @Override
public final void restore( int savepoint ) {
    while ( commandCount > savepoint ) {
      ( (Command) commands[--commandCount] ).execute( this );
    }
  }

  @Override
public final Evaluator pushAggregation( List<List<Member>> list ) {
    return pushClone( list );
  }

  /**
   * Returns true if the other object is a {@link EvaluatorImpl} with identical context.
 */
  @Override
public final boolean equals( Object obj ) {
    if ( !( obj instanceof EvaluatorImpl that ) ) {
      return false;
    }
    return Arrays.equals( this.currentMembers, that.currentMembers );
  }

  @Override
public final int hashCode() {
    return Util.hashArray( 0, this.currentMembers );
  }

  /**
   * Adds a slicer member to the evaluator context, and remember it as part of the slicer. The slicer members are passed
   * onto derived evaluators so that functions using those evaluators can choose to ignore the slicer members. One such
   * function is CrossJoin emptiness check.
   *
   * @param members
   *          members in slicer
   * @param membersByHierarchy
   *          members in slicer by hierarchy
 */
  public final void setSlicerContext( List<Member> members, Map<Hierarchy, Set<Member>> membersByHierarchy ) {
    for ( Member member : members ) {
      setContext( member );
    }
    slicerMembers.addAll( members );
    slicerMembersByHierarchy.putAll( membersByHierarchy );
  }

  /**
   * Return the list of slicer members in the current evaluator context.
   *
   * @return slicerMembers
 */
  @Override
  public final List<Member> getSlicerMembers() {
    return slicerMembers;
  }

  @Override
  public final Map<Hierarchy, Set<Member>> getSlicerMembersByHierarchy() {
    return slicerMembersByHierarchy;
  }

  /**
   * Sets the slicer tuple object, used later by native evaluation and non-empty crossjoins.
   *
   * @param tuples
   *          slicer
 */
  public final void setSlicerTuples( TupleList tuples ) {
    slicerTuples = tuples;
  }

  /**
   * Return the list of compound slicer tuples
 */
  public final TupleList getSlicerTuples() {
    return slicerTuples;
  }

  /**
   * Returns an optimized list of tuples related to the slicer based on the current evaluator. This function removes
   * overridden compound slicer members from the tuple list.
   *
   * TODO: Add Virtual Cube test cases, demonstrating unrelated dimensions. TODO: Test various Tuple List sizes - tuples
   * sizes that are bigger and smaller than list size
   *
   * @param dropWhatTheMeasureDoesNotReach
   *          whether a dimension the measure in context does not reach is taken out of the slicer
   *
   * @return optimized slicer tuple list
 */
  public final TupleList getOptimizedSlicerTuples( boolean dropWhatTheMeasureDoesNotReach ) {
    // removes members in the tuple list that are no longer compound.
    // for each member in the tuple, see if the evaluator is still set to
    // the current member
    if ( slicerTuples == null ) {
      return null;
    }
    int toRemove = 0;
    boolean[] removeMember = new boolean[slicerTuples.getArity()];
    for ( int i = 0; i < slicerTuples.get( 0 ).size(); i++ ) {
      Hierarchy h = slicerTuples.get( 0 ).get( i ).getHierarchy();
      // check to see if the current member is overridden
      // and not expanding.
      if ( !( getContext( h ) instanceof CompoundSlicerMember ) && ( getExpanding() != null
          && ( !getExpanding().getHierarchy().equals( h )
              || !( getExpanding() instanceof CompoundSlicerMember ) ) ) ) {
        toRemove++;
        removeMember[i] = true;
      }
      // A dimension the measure does not reach says nothing about its cells, so it goes too
      if ( !removeMember[i] && dropWhatTheMeasureDoesNotReach && currentMembers[0] instanceof Measure measure
          && measure.levelReached( slicerTuples.get( 0 ).get( i ).getLevel() ).isEmpty() ) {
        toRemove++;
        removeMember[i] = true;
      }
    }
    if ( toRemove == slicerTuples.getArity() ) {
      return null;
    }
    if ( toRemove > 0 ) {
      // collapse tuple
      final Set<List<Member>> processedTuples = new LinkedHashSet<>( slicerTuples.size() );
      for ( List<Member> tuple : slicerTuples ) {
        List<Member> tupleCopy = new ArrayList<>( slicerTuples.getArity() - toRemove );
        for ( int j = 0; j < tuple.size(); j++ ) {
          final Member member = tuple.get( j );
          if ( !removeMember[j] ) {
            tupleCopy.add( member );
          }
        }
        processedTuples.add( tupleCopy );
      }
      return new DelegatingTupleList( slicerTuples.getArity() - toRemove, new ArrayList<>(
          processedTuples ) );
    }
    return slicerTuples;
  }

  @Override
public final Member setContext( Member member ) {
    // Note: the body of this function is identical to calling
    // 'setContext(member, true)'. We inline the logic for performance.

    final CalculableMember m = (CalculableMember) member;
    final int ordinal = m.getHierarchy().getOrdinalInCube();
    final CalculableMember previous = currentMembers[ordinal];

    // If the context is unchanged, save ourselves some effort. It would be
    // a mistake to use equals here; we might treat the visual total member
    // 'Gender.All' the same as the true 'Gender.All' because they have the
    // same unique name, and that would be wrong.
    if ( m == previous ) {
      if ( m.isAll() && overwrites() ) {
        // the All member named again still sends the related hierarchies to All
        overwriteRelated( m, null );
      }
      return previous;
    }
    // We call 'exists' before 'removeCalcMember' for efficiency.
    // 'exists' has a smaller stack to search before 'removeCalcMember'
    // adds an 'ADD_CALCULATION' command.
    if ( !exists( ordinal ) ) {
      ensureCommandCapacity( commandCount + 3 );
      commands[commandCount++] = previous;
      commands[commandCount++] = ordinal;
      commands[commandCount++] = Command.SET_CONTEXT;
    }
    if ( previous.isEvaluated() ) {
      removeCalculation( previous, false );
    }
    currentMembers[ordinal] = m;
    if ( previous.isAll() && !m.isAll() && isNewPosition( ordinal ) ) {
      root.nonAllPositions[root.nonAllPositionCount] = ordinal;
      root.nonAllPositionCount++;
    }
    if ( m.isEvaluated() ) {
      addCalculation( m, false );
    }
    nonAllMembers = null;
    if ( overwrites() ) {
      overwriteRelated( m, null );
    }
    return previous;
  }

  @Override
public final void setContext( Member member, boolean safe ) {
    final CalculableMember m = (CalculableMember) member;
    final int ordinal = m.getHierarchy().getOrdinalInCube();
    final CalculableMember previous = currentMembers[ordinal];

    // If the context is unchanged, save ourselves some effort. It would be
    // a mistake to use equals here; we might treat the visual total member
    // 'Gender.All' the same as the true 'Gender.All' because they have the
    // same unique name, and that would be wrong.
    if ( m == previous ) {
      if ( safe && m.isAll() && overwrites() ) {
        overwriteRelated( m, null );
      }
      return;
    }

    // We call 'exists' before 'removeCalcMember' for efficiency.
    // 'exists' has a smaller stack to search before 'removeCalcMember'
    // adds an 'ADD_CALCULATION' command.
    if (safe && !exists( ordinal ) ) {
        ensureCommandCapacity( commandCount + 3 );
        commands[commandCount++] = previous;
        commands[commandCount++] = ordinal;
        commands[commandCount++] = Command.SET_CONTEXT;
    }
    if ( previous.isEvaluated() ) {
      removeCalculation( previous, false );
    }
    currentMembers[ordinal] = m;
    if ( previous.isAll() && !m.isAll() && isNewPosition( ordinal ) ) {
      root.nonAllPositions[root.nonAllPositionCount] = ordinal;
      root.nonAllPositionCount++;
    }
    if ( m.isEvaluated() ) {
      addCalculation( m, false );
    }
    nonAllMembers = null;
    if ( safe && overwrites() ) {
      overwriteRelated( m, null );
    }
  }

  /**
   * Returns whether a member of the hierarchy with a given ordinal has been preserved on the stack since the last
   * savepoint.
   *
   * @param ordinal
   *          Hierarchy ordinal
   * @return Whether there is a member with the given hierarchy ordinal on the stack
 */
  private boolean exists( int ordinal ) {
    for ( int i = commandCount - 1;; ) {
      final Command command = (Command) commands[i];
      switch ( command ) {
        case SAVEPOINT:
          return false;
        case SET_CONTEXT:
          final Integer memberOrdinal = (Integer) commands[i - 1];
          if ( ordinal == memberOrdinal ) {
            return true;
          }
          break;
        default:
          break;
      }
      i -= command.width;
    }
  }

  private boolean isNewPosition( int ordinal ) {
    for ( int nonAllPosition : root.nonAllPositions ) {
      if ( ordinal == nonAllPosition ) {
        return false;
      }
    }
    return true;
  }

  @Override
public final void setContext( List<Member> memberList ) {
    for (Member member : memberList) {
      if (member == null) {
          throw new IllegalArgumentException(NULL_MEMBER_IN + memberList);
      }
      setContext( member );
    }
  }

  @Override
public final void setContext( List<Member> memberList, boolean safe ) {
    for (Member member : memberList) {
      if (member == null) {
          throw new IllegalArgumentException(NULL_MEMBER_IN + memberList);
      }
      setContext( member, safe );
    }
  }

  @Override
public final void setContext( Member[] members ) {
    if ( overwrites() && members.length > 1 ) {
      setTuple( members, true );
      return;
    }
    for (Member member : members) {
      if (member == null) {
          throw new IllegalArgumentException(NULL_MEMBER_IN + Arrays.toString( members ));
      }
      setContext( member );
    }
  }

  @Override
public final void setContext( Member[] members, boolean safe ) {
    if ( safe && overwrites() && members.length > 1 ) {
      setTuple( members, true );
      return;
    }
    for (Member member : members) {
      if (member == null) {
          throw new IllegalArgumentException("member should be not null");
      }
      setContext( member, safe );
    }
  }

  /** Set while the related hierarchies of a set member are overwritten: those sets overwrite nothing further. */
  private boolean overwriting;

  /**
   * Whether a formula is worked out at this evaluator -- a calculated member's, an assignment's of the cube's script --
   * and passed on to the evaluators it pushes. Only what a formula sets overwrites related hierarchies: the
   * coordinates of a cell, the members of its axes and of the slicer, stand as they are named, as in
   * Analysis Services, where a contradiction among them leaves the cell empty; and a set an axis filters, which Analysis
   * Services narrows by Auto-Exists before it is read, is not widened here by a member the filter sets.
   */
  private boolean inFormula;

  /**
   * The dimension of the calculated member whose formula is worked out, where that member is no measure: its
   * formula overwrites nothing in its own dimension. Analysis Services reads such a member --
   * {@code [Geo].[DE] AS Aggregate({Germany})} -- like a choice crossed with the other attributes: beside the
   * Country attribute at France the cell is empty, beside Paris an Aggregate of the All member is Paris; the
   * formula of a calculated measure overwrites.
   */
  private Dimension quietDimension;

  /** How deep this evaluator is in tuples whose members are set one after another ({@link #beginTuple()}). */
  private int tupleDepth;

  /** Whether a member set now overwrites the related hierarchies of its dimension. */
  private boolean overwrites() {
    return root.attributeOverwrite && !overwriting && inFormula && tupleDepth == 0;
  }

  @Override
  public void beginTuple() {
    tupleDepth++;
  }

  @Override
  public void endTuple( Member[] members ) {
    tupleDepth--;
    if ( !overwrites() ) {
      return;
    }
    final Set<Hierarchy> own = new HashSet<>();
    for ( final Member member : members ) {
      if ( member == null ) {
        return; // left unfinished: its evaluation gives null and the context is restored
      }
      own.add( member.getHierarchy() );
    }
    for ( final Member member : members ) {
      overwriteRelated( (CalculableMember) member, own );
    }
  }

  /**
   * Sets a member on the engine's own walk -- the All member an aggregation list stands in for, the children an
   * assigned cell sums, the leaves a measure adds up over, a fold by unary operators, the cell a script's condition is
   * read at. Such a member is no coordinate a formula names, so it overwrites no related hierarchy (switch
   * attributeOverwrite), also within a formula: the children of a cell above assigned months summed with the fiscal
   * year overwriting the fiscal quarter counted the quarter of every year (a quota by quarter, July 2010).
   */
  private void walkTo( Member member ) {
    final boolean was = overwriting;
    overwriting = true;
    try {
      setContext( member );
    } finally {
      overwriting = was;
    }
  }

  /** The members of a tuple, set together: each overwrites the related hierarchies outside the tuple. */
  private void setTuple( Member[] members, boolean safe ) {
    beginTuple();
    try {
      for ( final Member member : members ) {
        if ( member == null ) {
          throw new IllegalArgumentException( NULL_MEMBER_IN + Arrays.toString( members ) );
        }
        setContext( member, safe );
      }
    } finally {
      endTuple( members );
    }
  }

  /**
   * Overwrites the other hierarchies of the set member's dimension, as Analysis Services overwrites related attributes
   * (switch {@code attributeOverwrite}): a hierarchy on the set
   * member's attribute or a coarser one takes the member the set one lies in (Germany set, the Country attribute at
   * France becomes Germany); one on a finer attribute goes to All (Germany set, the City attribute at Jena goes to
   * All); one on an attribute neither way related stays (the fiscal year set, the calendar quarter stays).
   * Related is what the hierarchies declare ({@link
   * EvaluatorRoot#coarserOrSame}). The All member sends a hierarchy related to its top level to All. A hierarchy at All
   * stays: its cells hold the set member's rows either way. Hierarchies of a tuple set as one are left out; a tuple
   * whose members are worked out one after another (MemberArrayValueCalc, each in the context of the ones before, as
   * Mondrian) overwrites as it goes -- Analysis Services keeps every member a tuple names, open for the switch.
   */
  private void overwriteRelated( CalculableMember set, Set<Hierarchy> tuple ) {
    if ( set.isCalculated() || set.isNull() || set.isMeasure() ) {
      return;
    }
    final Hierarchy hierarchy = set.getHierarchy();
    if ( hierarchy.getDimension().equals( quietDimension ) ) {
      return;
    }
    final List<? extends Hierarchy> hierarchies = hierarchy.getDimension().getHierarchies();
    if ( hierarchies.size() < 2 ) {
      return;
    }
    overwriting = true;
    try {
      for ( final Hierarchy other : hierarchies ) {
        if ( other.equals( hierarchy ) || tuple != null && tuple.contains( other ) ) {
          continue;
        }
        final CalculableMember at = currentMembers[other.getOrdinalInCube()];
        if ( at.isAll() || at.isCalculated() || at.isNull() ) {
          continue;
        }
        if ( set.isAll() ) {
          final List<? extends Level> levels = hierarchy.getLevels();
          final Level top = levels.get( levels.size() > 1 ? 1 : 0 );
          if ( !top.isAll() && root.coarserOrSame( top, at.getLevel() ) && other.hasAll() ) {
            setContext( other.getAllMember() );
          }
          continue;
        }
        if ( root.coarserOrSame( at.getLevel(), set.getLevel() ) ) {
          // the other hierarchy stands on the set member's attribute or a coarser one: it takes the member the set
          // one lies in there, read off the rows
          final Member over = root.determinedBy( this, set, at.getLevel() );
          if ( over != null && over != at ) {
            setContext( over );
          }
        } else if ( root.coarserOrSame( set.getLevel(), at.getLevel() ) && other.hasAll() ) {
          setContext( other.getAllMember() );
        }
      }
    } finally {
      overwriting = false;
    }
  }

  @Override
  public CalculableMember getContext( Hierarchy hierarchy ) {
    return currentMembers[hierarchy.getOrdinalInCube()];
  }

  @Override
public final Object evaluateCurrent() {
    // Get the member in the current context which is (a) calculated, and
    // (b) has the highest solve order. If there are no calculated members,
    // go ahead and compute the cell.
    Calculation maxSolveMember;
    switch ( calculationCount ) {
      case 0:
        if ( root.scripted ) {
          final Object assigned = assigned();
          if ( assigned != NOT_ASSIGNED ) {
            return assigned;
          }
        }
        if ( root.coarse && currentMembers[0] instanceof Measure stored && !stored.reachesEveryLevel()
            && !reachesTheContext( stored ) ) {
          return null;
        }
        if ( root.operatorHierarchies.length > 0 ) {
          final Object folded = foldByOperators();
          if ( folded != NOT_FOLDED ) {
            return folded;
          }
        }
        if ( currentMembers[0] instanceof Measure measure ) {
          final Optional<LeafWise> leafWise = measure.leafWise();
          if ( leafWise.isPresent() ) {
            return evaluateLeafWise( leafWise.get() );
          }
        }
        return readCell();

      case 1:
        maxSolveMember = calculations[0];
        break;

      default:
        maxSolveMember = switch (root.solveOrderMode) {
        case ABSOLUTE -> getAbsoluteMaxSolveOrder();
        case SCOPED -> getScopedMaxSolveOrder();
        default -> throw Util.unexpected( root.solveOrderMode );
        };
    }
    return evaluateFormula( maxSolveMember );
  }

  /**
   * The last pass of the cube's script a cell is read at: all of them, or within an assignment the
   * passes before it, within a frozen cell the passes before its freeze.
   */
  private int passLimit = Integer.MAX_VALUE;

  /**
   * Whether the facts of the measure reach the context's member on every hierarchy: a member on a level finer than the
   * granularity at which the measure's group reaches its dimension says nothing for it (Analysis
   * Services shows the months under the quarters of the sales quota empty).
   */
  private boolean reachesTheContext( Measure measure ) {
    for ( int i = 1; i < currentMembers.length; i++ ) {
      final Member member = currentMembers[i];
      if ( !member.isAll() && !member.isNull() && !member.isCalculated()
          && measure.levelReached( member.getLevel() ).isEmpty() ) {
        return false;
      }
    }
    return true;
  }

  /** Answered by {@link #assigned()} where no assignment of the script covers the cell. */
  private static final Object NOT_ASSIGNED = new Object();

  /**
   * A cell an assignment of the cube's script covers (Analysis Services' SCOPE and This): the formula of
   * the assignment with the last pass that covers it, worked out with the passes before it -- {@code This} and every
   * other cell it reads are what they were before the assignment (the second allocation of the months reads the weight
   * the first one gave them). A cell a freeze covers is read with the passes before the freeze.
   */
  private Object assigned() {
    final CellScript script = root.cellScript( this );
    int limit = passLimit;
    for ( final CellScript.Freeze freeze : script.freezes ) {
      if ( freeze.pass() < limit && covers( freeze.cells() ) ) {
        limit = freeze.pass();
      }
    }
    for ( final CellScript.Assignment assignment : script.values ) {
      if ( assignment.pass() <= limit && covers( assignment.cells() ) ) {
        final Object holds = holds( assignment );
        if ( holds instanceof NotLoaded ) {
          return holds;
        }
        if ( Boolean.TRUE.equals( holds ) ) {
          return evaluateAtPass( assignment.pass() - 1, assignment.formula() );
        }
      }
    }
    // above the cells of an assignment: the sum of the children, each worked out as the script has it
    final Hierarchy down = sumsUp( script, limit );
    if ( down != null ) {
      final int saved = passLimit;
      passLimit = limit;
      try {
        return sumOfChildren( down );
      } finally {
        passLimit = saved;
      }
    }
    if ( limit < passLimit ) {
      final int saved = passLimit;
      passLimit = limit;
      try {
        return evaluateCurrent();
      } finally {
        passLimit = saved;
      }
    }
    return NOT_ASSIGNED;
  }

  /**
   * The hierarchy to sum the children of where the context stands above the cells of a value assignment up to the
   * limit -- on one of its hierarchies at an ancestor of the members it chooses, on the others within them -- for a
   * measure that sums or counts; null where it stands above none (Analysis Services sums assigned cells up: F2013 of
   * the quota is the sum of its assigned quarters). An ancestor on a hierarchy other than All is preferred to the All
   * member. A measure the hierarchy's dimension is unrelated to sums nothing up.
   */
  private Hierarchy sumsUp( CellScript script, int limit ) {
    if ( !( currentMembers[0] instanceof Measure measure ) || !sums( measure ) ) {
      return null;
    }
    for ( final CellScript.Assignment assignment : script.values ) {
      if ( assignment.pass() > limit ) {
        continue;
      }
      Hierarchy down = null;
      boolean within = true;
      for ( final Map.Entry<Hierarchy, Set<Member>> entry : assignment.cells().members().entrySet() ) {
        final Hierarchy hierarchy = entry.getKey();
        final Member member = currentMembers[hierarchy.getOrdinalInCube()];
        if ( entry.getValue().contains( member ) ) {
          continue;
        }
        final boolean ancestor = assignment.cells().above().get( hierarchy ).contains( member );
        if ( ancestor && ( down == null || down != null && currentMembers[down.getOrdinalInCube()].isAll() ) ) {
          down = hierarchy;
          continue;
        }
        if ( member.isAll() ) {
          if ( standsWithin( hierarchy, entry.getValue() ) ) {
            continue;
          }
          if ( !entry.getValue().isEmpty() ) {
            down = down == null ? hierarchy : down;
            continue;
          }
        }
        if ( !ancestor ) {
          within = false;
          break;
        }
      }
      // a measure its dimension is unrelated to stands alike at every member: there is nothing to sum; cells assigned
      // below the granularity of the measure's group do not sum up into the cells it reaches (Analysis Services: Q1
      // F2012 of the quota keeps its fact, its months assigned below the quarters)
      if ( within && down != null && measure.varies( down.getDimension() )
          && reachesAnyOf( measure, assignment.cells().members().get( down ) ) ) {
        return down;
      }
    }
    return null;
  }

  /** Whether the facts of the measure reach the level of one of the members. */
  private static boolean reachesAnyOf( Measure measure, Set<Member> members ) {
    if ( measure.reachesEveryLevel() ) {
      return true;
    }
    for ( final Member member : members ) {
      if ( measure.levelReached( member.getLevel() ).isPresent() ) {
        return true;
      }
    }
    return false;
  }

  /** Whether a measure's cells are the sum of their children's: one that sums or counts. */
  private static boolean sums( Measure measure ) {
    final Object aggregator = measure.getPropertyValue(
        StandardProperty.AGGREGATION_TYPE.getName() );
    return aggregator instanceof Aggregator known
        && ( "sum".equalsIgnoreCase( known.getName() ) || "count".equalsIgnoreCase( known.getName() ) );
  }

  /**
   * The sum of the children of the context's member of the hierarchy, each worked out in its turn -- those that stand
   * in rows with the context's members of the dimension's other hierarchies (Analysis Services' auto-exists: F2013 of
   * the Fiscal Year attribute sums the fiscal year F2013, not every year of the Fiscal hierarchy).
   */
  private Object sumOfChildren( Hierarchy hierarchy ) {
    final List<Member> children = getCatalogReader().getMemberChildren( currentMembers[hierarchy.getOrdinalInCube()] );
    final List<Member> others = new ArrayList<>();
    for ( final Hierarchy other : hierarchy.getDimension().getHierarchies() ) {
      final Member at = currentMembers[other.getOrdinalInCube()];
      if ( !other.equals( hierarchy ) && !at.isAll() && !at.isCalculated() && !at.isNull() ) {
        others.add( at );
      }
    }
    final int savepoint = savepoint();
    try {
      Object notLoaded = null;
      double total = 0;
      boolean any = false;
      for ( final Member child : children ) {
        if ( others.stream().anyMatch( at -> !root.sharedRows( this ).standTogether( at, child ) ) ) {
          continue;
        }
        setContext( child );
        final Object value = evaluateCurrent();
        if ( value instanceof NotLoaded ) {
          notLoaded = value;
        } else if ( value instanceof Throwable ) {
          return value;
        } else if ( value instanceof Number number ) {
          total += number.doubleValue();
          any = true;
        }
      }
      if ( notLoaded != null ) {
        return notLoaded;
      }
      return any ? total : null;
    } finally {
      restore( savepoint );
    }
  }

  /**
   * Whether the conditions an assignment stands under hold ({@code IF … THEN … END IF}): each asked at the default
   * members with the passes before the assignment, kept for the query once its cells are loaded; a condition whose
   * cells are not loaded yet -- the cell reader missed while it was asked -- answers the marker, so that the cell is
   * asked for again: IsEmpty over a cell not loaded answers false, which is not the condition's answer.
   */
  private Object holds( CellScript.Assignment assignment ) {
    for ( final Object condition : assignment.conditions() ) {
      Object kept = root.conditionHolds( condition );
      if ( kept == null ) {
        final EvaluatorImpl at = push();
        for ( final CalculableMember member : root.defaultMembers ) {
          at.setContext( member );
        }
        final int missesBefore = cellReader.getMissCount();
        final Object value = at.evaluateAtPass( assignment.pass() - 1, condition );
        // a cell the condition reads that is not loaded yet answers a stand-in IsEmpty and the like do not see
        if ( value instanceof NotLoaded || cellReader.getMissCount() != missesBefore ) {
          return NotLoaded.INSTANCE;
        }
        kept = value instanceof Number number ? number.doubleValue() != 0 : Boolean.TRUE.equals( value );
        root.conditionHolds( condition, (Boolean) kept );
      }
      if ( !Boolean.TRUE.equals( kept ) ) {
        return false;
      }
    }
    return true;
  }

  /**
   * The value the script gives a property of the cell: the assignment of that property with the last pass that covers
   * the cell and whose conditions hold, worked out with the passes before it; null where none does.
   */
  private Object scripted( ScriptCommandDef.CellProperty property ) {
    if ( !root.scripted ) {
      return null;
    }
    for ( final CellScript.Assignment assignment : root.cellScript( this ).properties ) {
      if ( assignment.property() == property && assignment.pass() <= passLimit && covers( assignment.cells() )
          && Boolean.TRUE.equals( holds( assignment ) ) ) {
        return evaluateAtPass( assignment.pass() - 1, assignment.formula() );
      }
    }
    return null;
  }

  /**
   * The locale the script gives the cell ({@code Language(This) = …}, each currency its own): a Windows
   * locale identifier or a language tag; null where the script gives none, or one this engine does not know.
   */
  public final Locale scriptedLocale() {
    final Object language = scripted( ScriptCommandDef.CellProperty.LANGUAGE );
    if ( language instanceof Number lcid ) {
      return Lcids.localeOf( lcid.intValue() ).orElse( null );
    }
    if ( language instanceof String text && !text.isBlank() ) {
      try {
        return Lcids.localeOf( Integer.parseInt( text.strip() ) ).orElse( null );
      } catch ( NumberFormatException e ) {
        return Locale.forLanguageTag( text.strip() );
      }
    }
    return null;
  }

  /** A formula of the script worked out with the passes up to {@code pass}; a formula that failed is the error. */
  private Object evaluateAtPass( int pass, Object formula ) {
    if ( !( formula instanceof Calc<?> calc ) ) {
      return formula;
    }
    final int saved = passLimit;
    final int savepoint = savepoint();
    passLimit = pass;
    try {
      return calc.evaluate( this );
    } finally {
      restore( savepoint );
      passLimit = saved;
    }
  }

  /**
   * Whether the context stands in the cells: on each hierarchy the cells name, at one of their members; at the All
   * member where another hierarchy of the dimension stands at a member in rows with one of them (Analysis Services
   * reads FQ1 2013 of the Fiscal hierarchy as within the Fiscal Year 2013 its scope chooses).
   */
  private boolean covers( CellScript.Cells cells ) {
    for ( final Map.Entry<Hierarchy, Set<Member>> entry : cells.members().entrySet() ) {
      final Member member = currentMembers[entry.getKey().getOrdinalInCube()];
      if ( entry.getValue().contains( member ) ) {
        continue;
      }
      if ( !member.isAll() || !standsWithin( entry.getKey(), entry.getValue() ) ) {
        return false;
      }
    }
    return true;
  }

  /**
   * Whether a member of another hierarchy of the dimension in the context determines one of the members: it shares
   * rows with exactly one member of their level, and that one is among them -- FQ1 2013 lies within F2013; F2011
   * shares rows with many months and lies within none, so a scope of months does not choose it.
   */
  private boolean standsWithin( Hierarchy hierarchy, Set<Member> members ) {
    final Set<Level> levels = new LinkedHashSet<>();
    for ( final Member member : members ) {
      levels.add( member.getLevel() );
    }
    for ( final Hierarchy other : hierarchy.getDimension().getHierarchies() ) {
      if ( other.equals( hierarchy ) ) {
        continue;
      }
      final Member at = currentMembers[other.getOrdinalInCube()];
      if ( at.isAll() || at.isCalculated() || at.isNull() ) {
        continue;
      }
      for ( final Level level : levels ) {
        Member only = null;
        int together = 0;
        for ( final Member candidate : getCatalogReader().getLevelMembers( level, false ) ) {
          if ( root.sharedRows( this ).standTogether( at, candidate ) ) {
            only = candidate;
            if ( ++together > 1 ) {
              break;
            }
          }
        }
        if ( together == 1 && members.contains( only ) ) {
          return true;
        }
      }
    }
    return false;
  }

  /** Answered by {@link #foldByOperators()} where no member of the context folds: the cell is read as it is. */
  private static final Object NOT_FOLDED = new Object();

  /**
   * A cell at a parent of a hierarchy whose members carry unary operators (Analysis Services' UnaryOperatorColumn):
   * the fold of its children, each worked out in its turn, by its operator -- {@code +} adds it, {@code -} subtracts
   * it, {@code ~} leaves it out, {@code *} and {@code /} work on the total of the siblings before it, a number weighs
   * it; in the siblings' order. Not the sum of the facts below the parent: Net Income = Operating Profit + Other Income
   * and Expense - Taxes, Balance Sheet = Assets - Liabilities and Owners Equity = 0.
   * A child not loaded yet is asked for with the others; a parent none of whose children has a value is empty. A
   * measure of a group the dimension is unrelated to does not fold (Analysis Services applies the operators to the
   * measure groups of the dimension).
   */
  private Object foldByOperators() {
    final Measure measure = currentMembers[0] instanceof Measure stored ? stored : null;
    // a formula of its own comes first, whatever another hierarchy folds: Average Unit Price at the default
    // organization, a parent, is Net Sales over Units there, not the sum of the ratios of the organizations below
    for ( final int ordinal : root.operatorHierarchies ) {
      final Member member = currentMembers[ordinal];
      if ( member.isNull() || member.isCalculated() || measure != null && !measure.varies( member.getDimension() ) ) {
        continue;
      }
      final Object formula = member.getPropertyValue( Hierarchy.CUSTOM_ROLLUP );
      if ( formula != null && !formula.toString().isBlank() ) {
        return customRollup( formula.toString() );
      }
    }
    for ( final int ordinal : root.operatorHierarchies ) {
      final Member member = currentMembers[ordinal];
      if ( member.isNull() || member.isCalculated() ) {
        continue;
      }
      // only a measure whose facts reach the dimension folds by it: Web Sales does not vary by Organization, its
      // value stands at every organization alike, and a fold of the copies would weigh it by every child
      if ( measure != null && !measure.varies( member.getDimension() ) ) {
        continue;
      }
      final List<Member> children = getCatalogReader().getMemberChildren( member );
      if ( children.isEmpty() ) {
        continue;
      }
      final int savepoint = savepoint();
      try {
        Object notLoaded = null;
        double total = 0;
        boolean any = false;
        for ( final Member child : children ) {
          final Object given = child.getPropertyValue( Hierarchy.UNARY_OPERATOR );
          final String operator = given == null ? "" : given.toString().strip();
          if ( "~".equals( operator ) ) {
            continue;
          }
          setContext( child );
          final Object value = evaluateCurrent();
          if ( value instanceof NotLoaded ) {
            notLoaded = value;
            continue;
          }
          if ( value instanceof Throwable ) {
            return value;
          }
          if ( !( value instanceof Number number ) ) {
            continue;
          }
          final double v = number.doubleValue();
          switch ( operator ) {
            case "", "+" -> total += v;
            case "-" -> total -= v;
            case "*" -> total *= v;
            case "/" -> total /= v;
            default -> total += v * weight( operator );
          }
          any = true;
        }
        if ( notLoaded != null ) {
          return notLoaded;
        }
        return any ? total : null;
      } finally {
        restore( savepoint );
      }
    }
    return NOT_FOLDED;
  }

  /**
   * A member's own rollup, an MDX formula in place of the fold of its children (Analysis Services' CustomRollupColumn):
   * Average Unit Price = Net Sales / Units. Worked out in the cell's context, the
   * formula's own members in their places; compiled once per text and query. A formula that does not parse or resolve
   * is the cell's error.
   */
  private Object customRollup( String formula ) {
    Calc<?> calc = root.customRollups.get( formula );
    if ( calc == null ) {
      try {
        final Expression resolved = root.query.createValidator()
            .validate( root.connection.parseExpression( formula ), true );
        calc = root.query.compileExpression( resolved, true, ResultStyle.VALUE );
      } catch ( RuntimeException e ) {
        return e;
      }
      root.customRollups.put( formula, calc );
    }
    final int savepoint = savepoint();
    try {
      return calc.evaluate( this );
    } finally {
      restore( savepoint );
    }
  }

  /** A weight as an operator gives it ({@code .75}); a text that is no number adds the child as it is. */
  private static double weight( String operator ) {
    try {
      return Double.parseDouble( operator );
    } catch ( NumberFormatException e ) {
      return 1;
    }
  }

  /**
   * The cell of the context as the cell reader holds it. Seam A: the CellValue state delivered by the cell/cache layer
   * unwrapped into the calc-layer conventions (MDX NULL is Java null, NotLoaded propagates as the marker object, an
   * evaluation error is represented by its Throwable).
   */
  private Object readCell() {
    final CellValue cv = cellReader.get( this );
    return switch ( cv ) {
      case NullValue v -> null;
      case NotLoaded n -> n;
      case ErrorValue e -> e.cause();
      case ObjectValue ov -> ov.value();
    };
  }

  /**
   * A cell worked out from the leaves of a hierarchy (Analysis Services' semiadditive measures and measure
   * expressions): the members of the leaf level below the context's member of that hierarchy, each read as a cell --
   * its facts summed -- and made one value. A leaf that is not loaded yet is asked for with every other one, so that
   * the cell reader loads them together; the cell is not loaded until all are.
   */
  private Object evaluateLeafWise( LeafWise leafWise ) {
    if ( !leafWise.readsLeaves() ) {
      return readCell();
    }
    if ( leafWise instanceof LeafWise.ByAccount byAccount ) {
      // the account type of the cell's account decides; a type that sums is read as one cell
      Object type = null;
      for ( Hierarchy accounts : byAccount.accounts() ) {
        final Member account = currentMembers[accounts.getOrdinalInCube()];
        if ( !account.isAll() ) {
          type = account.getPropertyValue( byAccount.typeProperty() );
          break;
        }
      }
      final LeafWise.Combine combine = type == null ? null
          : byAccount.combines().get( String.valueOf( type ) );
      if ( combine == null ) {
        return readCell();
      }
      final List<Member> leaves = leavesOf( byAccount.leaf() );
      final int savepoint = savepoint();
      try {
        return overTime( new LeafWise.OverTime( byAccount.leaf(), combine ),
            leaves );
      } finally {
        restore( savepoint );
      }
    }
    final Member measure = currentMembers[0];
    if ( leafWise instanceof LeafWise.Expression expression
        && !expression.directSlice().isEmpty() && standsAt( expression.directSlice() ) ) {
      // at the direct slice the measure is what its facts say: a dollar is a dollar
      return readCell();
    }
    final List<Member> leaves = leavesOf( leafWise.leaf() );
    final int savepoint = savepoint();
    try {
      return switch ( leafWise ) {
        case LeafWise.OverTime overTime -> overTime( overTime, leaves );
        case LeafWise.Expression expression ->
            expression( expression, measure, leaves );
        case LeafWise.ByAccount byAccount -> readCell();
      };
    } finally {
      restore( savepoint );
    }
  }

  /** Whether the context stands at each of the members, with no set of members in their place. */
  private boolean standsAt( List<Member> members ) {
    for ( Member member : members ) {
      final Hierarchy hierarchy = member.getHierarchy();
      if ( !member.equals( currentMembers[hierarchy.getOrdinalInCube()] ) || aggregatesOver( hierarchy ) ) {
        return false;
      }
    }
    return true;
  }

  private boolean aggregatesOver( Hierarchy hierarchy ) {
    if ( aggregationLists == null ) {
      return false;
    }
    for ( List<List<Member>> list : aggregationLists ) {
      // the first tuple names the hierarchies the list stands for
      if ( !list.isEmpty() && list.get( 0 ).stream().anyMatch( member -> member.getHierarchy().equals( hierarchy ) ) ) {
        return true;
      }
    }
    return false;
  }

  /** The members of the leaf level below the context's member of the leaf's hierarchy, in their order. */
  private List<Member> leavesOf( Level leaf ) {
    final Member at = currentMembers[leaf.getHierarchy().getOrdinalInCube()];
    if ( leaf.equals( at.getLevel() ) ) {
      return List.of( at );
    }
    final List<Member> all = getCatalogReader().getLevelMembers( leaf, false );
    if ( at.isAll() ) {
      return all;
    }
    final List<Member> below = new ArrayList<>();
    for ( Member member : all ) {
      if ( member.isChildOrEqualTo( at ) ) {
        below.add( member );
      }
    }
    return below;
  }

  /** The leaves' sums made one value over time: their mean, or the first or last one with a value. */
  private Object overTime( LeafWise.OverTime overTime, List<Member> leaves ) {
    final LeafWise.Combine combine = overTime.combine();
    if ( combine == LeafWise.Combine.FIRST_CHILD
        || combine == LeafWise.Combine.LAST_CHILD ) {
      if ( leaves.isEmpty() ) {
        return null;
      }
      walkTo( combine == LeafWise.Combine.FIRST_CHILD ? leaves.get( 0 )
          : leaves.get( leaves.size() - 1 ) );
      // not loaded, an error, empty or a value: the cell is what the leaf is
      return readCell();
    }
    Object notLoaded = null;
    Object first = null;
    Object last = null;
    double sum = 0;
    int counted = 0;
    for ( Member leaf : leaves ) {
      walkTo( leaf );
      final Object value = readCell();
      if ( value instanceof NotLoaded ) {
        notLoaded = value;
        continue;
      }
      if ( value instanceof Throwable ) {
        return value;
      }
      if ( value == null ) {
        continue;
      }
      if ( first == null ) {
        first = value;
      }
      last = value;
      if ( value instanceof Number number ) {
        sum += number.doubleValue();
        counted++;
      }
    }
    if ( notLoaded != null ) {
      return notLoaded;
    }
    return switch ( overTime.combine() ) {
      case AVERAGE -> counted == 0 ? null : sum / counted;
      case FIRST -> first;
      case LAST -> last;
      case FIRST_CHILD, LAST_CHILD -> throw new IllegalStateException( "read above" );
    };
  }

  /**
   * A measure expression over the leaves: at each, the measure's sum and the other measure's value there -- read as that
   * measure is read, over a set of members of the bridged dimension aggregated as always -- multiplied or divided, cut
   * to the scale towards zero, and the results summed (Analysis Services converts each day's sales at that day's rate
   * and keeps four decimals of a Currency:). A leaf without both values adds nothing, nor does a quotient by zero.
   */
  private Object expression( LeafWise.Expression expression, Member measure,
      List<Member> leaves ) {
    final boolean divide = expression.operator() == LeafWise.Operator.DIVIDE;
    final Integer scale = expression.scale();
    final double unit = scale == null ? 1 : Math.pow( 10, scale );
    Object notLoaded = null;
    long ticks = 0;
    double sum = 0;
    boolean any = false;
    for ( Member leaf : leaves ) {
      setContext( leaf );
      setContext( measure );
      final Object value = readCell();
      setContext( expression.measure() );
      final Object other = evaluateCurrent();
      if ( value instanceof NotLoaded || other instanceof NotLoaded ) {
        notLoaded = value instanceof NotLoaded ? value : other;
        continue;
      }
      if ( value instanceof Throwable ) {
        return value;
      }
      if ( other instanceof Throwable ) {
        return other;
      }
      if ( !( value instanceof Number v ) || !( other instanceof Number o ) || ( divide && o.doubleValue() == 0 ) ) {
        continue;
      }
      any = true;
      if ( scale == null ) {
        sum += divide ? v.doubleValue() / o.doubleValue() : v.doubleValue() * o.doubleValue();
      } else {
        // in units of the scale, as Analysis Services holds a Currency: the measure as a whole number of units, the
        // product or quotient cut to a whole number of them
        final double units = Math.rint( v.doubleValue() * unit );
        ticks += (long) ( divide ? units / o.doubleValue() : units * o.doubleValue() );
      }
    }
    if ( notLoaded != null ) {
      return notLoaded;
    }
    if ( !any ) {
      return null;
    }
    return scale == null ? sum : ticks / unit;
  }

  private Object evaluateFormula( Calculation maxSolveMember ) {
    final int savepoint = savepoint();
    // putting the calculated member's hierarchy back to its default is the engine's step, not a member a formula sets
    // (switch attributeOverwrite): under a calculated measure's formula it sent the sister hierarchies to All, and a
    // calculated slicer member was worked out at the year instead of the month the rows name
    final boolean wasOverwriting = overwriting;
    overwriting = true;
    try {
      maxSolveMember.setContextIn( this );
    } finally {
      overwriting = wasOverwriting;
    }
    final Calc calc = maxSolveMember.getCompiledExpression( root );
    final Object o;
    final boolean wasInFormula = inFormula;
    final Dimension wasQuiet = quietDimension;
    inFormula = true;
    quietDimension = maxSolveMember instanceof Member formula && !formula.isMeasure()
        ? formula.getHierarchy().getDimension() : null;
    try {
      // the formula of a cell reads whole levels, also while an axis is sorted or filtered by it (Analysis Services
      // counts every subcategory under WHERE Boats); with the narrowing left on, the value kept for the formula would
      // carry the axis' narrowing into the cell
      setNarrowsByRows( false );
      o = calc.evaluate( this );
    } finally {
      restore( savepoint );
      inFormula = wasInFormula;
      quietDimension = wasQuiet;
    }
    return o;
  }

  public void setExpanding( Member member ) {
    assert member != null;
    ensureCommandCapacity( commandCount + 3 );
    commands[commandCount++] = this.expandingMember;
    commands[commandCount++] = this.firstExpanding;
    commands[commandCount++] = Command.SET_EXPANDING;
    expandingMember = member;
    firstExpanding = true; // REVIEW: is firstExpanding used?

    final int totalCommandCount = commandCount + ancestorCommandCount;
    if ( totalCommandCount > root.recursionCheckCommandCount ) {
      checkRecursion( this, commandCount - 4 );

      // Set the threshold where we will next check for infinite
      // recursion.
      root.recursionCheckCommandCount = totalCommandCount + ( root.defaultMembers.length << 4 );
    }
  }

  /**
   * Returns the calculated member being currently expanded.
   *
   * 
   * This can be useful if many calculated members are generated with essentially the same expression. The compiled
   * expression can call this method to find which instance of the member is current, and therefore the calculated
   * members can share the same {@link Calc} object.
   *
   * @return Calculated member currently being expanded
 */
  public Member getExpanding() {
    return expandingMember;
  }

  /**
   * Makes sure that there is no evaluator with identical context on the stack.
   *
   * @param eval
   *          Evaluator
   * @throws org.eclipse.daanse.olap.fun.MondrianEvaluationException
   *           if there is a loop
 */
  private static void checkRecursion( EvaluatorImpl eval, int c ) {
    CalculableMember[] members = eval.currentMembers.clone();

    // Find an ancestor evaluator that has identical context to this one:
    // same member context, and expanding the same calculation.
    while ( true ) {
      if ( c < 0 ) {
        eval = eval.parent;
        if ( eval == null ) {
          return;
        }
        c = eval.commandCount - 1;
      } else {
        Command command = (Command) eval.commands[c];
        switch ( command ) {
          case SET_CONTEXT:
            int memberOrdinal = (Integer) eval.commands[c - 1];
            CalculableMember member = (CalculableMember) eval.commands[c - 2];
            members[memberOrdinal] = member;
            break;
          case SET_EXPANDING:
            Member expanding = (CalculableMember) eval.commands[c - 2];
            if ( Arrays.equals( members, eval.currentMembers ) && expanding == eval.expandingMember ) {
              throw new DaanseEvaluationException(new StringBuilder("Infinite loop while evaluating calculated member '")
                      .append(eval.expandingMember).append("'; context stack is ")
                      .append(eval.getContextString()).toString());
            }
            break;
          default:
            break;
        }
        c -= command.width;
      }
    }
  }

  private String getContextString() {
    CalculableMember[] members = currentMembers.clone();
    final boolean skipDefaultMembers = true;
    final StringBuilder buf = new StringBuilder( "{" );
    int frameCount = 0;
    boolean changedSinceLastSavepoint = false;
    for ( EvaluatorImpl eval = this; eval != null; eval = eval.parent ) {
      if ( eval.expandingMember == null ) {
        continue;
      }
      for ( int c = eval.commandCount - 1; c > 0; ) {
        Command command = (Command) eval.commands[c];
        switch ( command ) {
          case SAVEPOINT:
            if ( changedSinceLastSavepoint ) {
              if ( frameCount++ > 0 ) {
                buf.append( ", " );
              }
              buf.append( "(" );
              int memberCount = 0;
              for ( Member m : members ) {
                if ( skipDefaultMembers && m == m.getHierarchy().getDefaultMember() ) {
                  continue;
                }
                if ( memberCount++ > 0 ) {
                  buf.append( ", " );
                }
                buf.append( m.getUniqueName() );
              }
              buf.append( ")" );
            }
            changedSinceLastSavepoint = false;
            break;
          case SET_CONTEXT:
            changedSinceLastSavepoint = true;
            int memberOrdinal = (Integer) eval.commands[c - 1];
            CalculableMember member = (CalculableMember) eval.commands[c - 2];
            members[memberOrdinal] = member;
            break;
          default:
            break;
        }
        c -= command.width;
      }
    }
    buf.append( "}" );
    return buf.toString();
  }

  @Override
public final Object getProperty( String name, Object defaultValue ) {
    // under SCOPED the member that gives the value is not the one with the highest solve order: its format (and
    // every other cell property) is the cell's, as the value is; without a property of its own the
    // highest solve order decides, as under ABSOLUTE
    if ( root.solveOrderMode == SolveOrderMode.SCOPED && calculationCount > 0
        && getScopedMaxSolveOrder() instanceof Member giving ) {
      final Object own = giving.getPropertyValue( name );
      if ( own != null ) {
        return own;
      }
    }
    Object o = defaultValue;
    int maxSolve = Integer.MIN_VALUE;
    int i = -1;
    for ( Member member : getNonAllMembers() ) {
      i++;
      // more than one usage
      if ( member == null ) {
        if ( getLogger().isDebugEnabled() ) {
          getLogger().debug( new StringBuilder("EvaluatorImpl.getProperty: member == null  , count=")
              .append(i).toString() );
        }
        continue;
      }

      // Don't call member.getPropertyValue unless this member's
      // solve order is greater than one we've already seen.
      // The getSolveOrder call is cheap call compared to the
      // getPropertyValue call, and when we're evaluating millions
      // of members, this has proven to make a significant performance
      // difference.
      final int solve = member.getSolveOrder();
      if ( solve > maxSolve ) {
        final Object p = member.getPropertyValue( name );
        if ( p != null ) {
          o = p;
          maxSolve = solve;
        }
      }
    }
    return o;
  }

  /**
   * Returns the format string for this cell. This is computed by evaluating the format expression in the current
   * context, and therefore different cells may have different format strings.
   *
   *  return != null
 */
  @Override
public final String getFormatString() {
    // the script's Format_String(This) comes before the member's
    final Object scripted = scripted( ScriptCommandDef.CellProperty.FORMAT_STRING );
    if ( scripted != null && !( scripted instanceof Throwable ) ) {
      return scripted.toString();
    }
    final Expression formatExp = (Expression) getProperty( StandardProperty.FORMAT_EXP_PARSED.getName(), null );
    if ( formatExp == null ) {
      return "Standard";
    }
    final Calc formatCalc = root.getCompiled( formatExp, true, null );
    final Object o = formatCalc.evaluate( this );
    if ( o == null ) {
      return "Standard";
    }
    return o.toString();
  }

  private Format getFormat() {
    final String formatString = getFormatString();
    return getFormat( formatString );
  }

  private Format getFormat( String formatString ) {
    return Format.get( formatString, root.connection.getLocale() );
  }

  @Override
public final Locale getConnectionLocale() {
    return root.connection.getLocale();
  }

  @Override
public final String format( Object o ) {
    if ( o instanceof Throwable ) {
      return "#ERR: " + o.toString();
    }
    Format format = getFormat();
    return format.formatCell( o );
  }

  @Override
public final String format( Object o, String formatString ) {
    if ( o instanceof Throwable ) {
      return "#ERR: " + o.toString();
    }
    Format format = getFormat( formatString );
    return format.formatCell( o );
  }

  /**
   * Creates a key which uniquely identifes an expression and its context. The context includes members of dimensions
   * which the expression is dependent upon.
 */
  private Object getExpResultCacheKey( ExpCacheDescriptor descriptor ) {
    boolean includeAggregationList = false;
    if ( aggregationLists != null && !aggregationLists.isEmpty() ) {
      // Don't include empty aggregation lists in the cache key or we'll get
      // a ton of cache misses due to empty collections with different hash codes
      // across different Evaluators
      includeAggregationList = true;
    }

    // in NON EMPTY mode the result depends on everything, e.g.
    // "NON EMPTY [Customer].[Name].members" may return different results
    // for 1997-01 and 1997-02
    final List<Object> key;
    if ( nonEmpty ) {
      key = new ArrayList<>( currentMembers.length + ( includeAggregationList ? 2 : 1 ) );
      key.add( descriptor.getExp() );
      // noinspection ManualArrayToCollectionCopy
      key.addAll(Arrays.asList(currentMembers));
    } else {
      final int[] hierarchyOrdinals = descriptor.getDependentHierarchyOrdinals();
      key = new ArrayList<>( hierarchyOrdinals.length + ( includeAggregationList ? 2 : 1 ) );
      key.add( descriptor.getExp() );
      for ( final int hierarchyOrdinal : hierarchyOrdinals ) {
        final Member member = currentMembers[hierarchyOrdinal];
        assert member != null;
        key.add( member );
      }
    }
    // See MONDRIAN-2713
    if ( includeAggregationList ) {
      key.add( aggregationLists );
    }
    return key;
  }

  @Override
public final Object getCachedResult( ExpCacheDescriptor cacheDescriptor ) {
    // Look up a cached result, and if not present, compute one and add to
    // cache. Use a dummy value to represent nulls.
    final Object key = getExpResultCacheKey( cacheDescriptor );
    Object result = root.getCacheResult( key );
    if ( result == null ) {
      boolean aggCacheDirty = cellReader.isDirty();
      int aggregateCacheMissCountBefore = cellReader.getMissCount();
      int selfReadsBefore = root.selfReadNamedSets();
      result = cacheDescriptor.evaluate( this );
      int aggregateCacheMissCountAfter = cellReader.getMissCount();

      boolean isValidResult;

      if ( selfReadsBefore != root.selfReadNamedSets() ) {
        // it read a named set still being evaluated and got the set's empty stand-in: kept not even for this pass,
        // the next reader computes it over the finished set (a TopPercent keyed by an Aggregate over a NonEmpty named
        // set, inside a slicer that set reads, kept the choice of its first member)
        return result;
      }
      if ( !aggCacheDirty && ( aggregateCacheMissCountBefore == aggregateCacheMissCountAfter ) ) {
        // Cache the evaluation result as valid result if the
        // evaluation did not use any missing aggregates. Missing
        // aggregates could be used when aggregate cache is not fully
        // loaded, or if new missing aggregates are seen.
        isValidResult = true;
      } else {
        // Cache the evaluation result as invalid result if the
        // evaluation uses missing aggregates.
        isValidResult = false;
      }
      root.putCacheResult( key, result == null ? nullResult : result, isValidResult );
    } else if ( result == nullResult ) {
      result = null;
    }

    return result;
  }

  public final void clearExpResultCache( boolean clearValidResult ) {
    root.clearResultCache( clearValidResult );
  }

  @Override
public final boolean isNonEmpty() {
    return nonEmpty;
  }

  @Override
public final void setNonEmpty( boolean nonEmpty ) {
    if ( nonEmpty != this.nonEmpty ) {
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = this.nonEmpty;
      commands[commandCount++] = Command.SET_NON_EMPTY;
      this.nonEmpty = nonEmpty;
    }
  }

  @Override
public final RuntimeException newEvalException( Object context, String s ) {
    return new DaanseEvaluationException(s);
  }

  @Override
public final NamedSetEvaluator getNamedSetEvaluator( NamedSet namedSet, boolean create ) {
    return root.evaluateNamedSet( namedSet, create );
  }

  @Override
public final SetEvaluator getSetEvaluator( Expression exp, boolean create ) {
    return root.evaluateSet( exp, create );
  }

  @Override
public final int getMissCount() {
    return cellReader.getMissCount();
  }

  @Override
public final Object getParameterValue( ParameterSlot slot ) {
    return root.getParameterValue( slot );
  }

  final public void addCalculation( Calculation calculation, boolean reversible ) {
    assert calculation != null;
    calculations[calculationCount++] = calculation;

    if ( reversible && !( calculation instanceof CalculableMember ) ) {
      // Add command to remove this calculation.
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = calculation;
      commands[commandCount++] = Command.REMOVE_CALCULATION;
    }
  }

  /**
   * Returns the member with the highest solve order according to AS2000 rules. This was the behavior prior to solve
   * order mode being configurable.
   *
   * 
   * The SOLVE_ORDER value is absolute regardless of where it is defined; e.g. a query defined calculated member with a
   * SOLVE_ORDER of 1 always takes precedence over a cube defined value of 2.
   *
   * 
   * No special consideration is given to the aggregate function.
 */
  private Calculation getAbsoluteMaxSolveOrder() {
    // Find member with the highest solve order.
    Calculation maxSolveMember = calculations[0];
    for ( int i = 1; i < calculationCount; i++ ) {
      Calculation member = calculations[i];
      if ( expandsBefore( member, maxSolveMember ) ) {
        maxSolveMember = member;
      }
    }
    return maxSolveMember;
  }

  /**
   * Returns the member with the highest solve order according to AS2005 scoping rules.
   *
   * 
   * By default, cube calculated members are resolved before any session scope calculated members, and session scope
   * members are resolved before any query defined calculation. The SOLVE_ORDER value only applies within the scope in
   * which it was defined.
   *
   * 
   * The aggregate function is always applied to base members; i.e. as if SOLVE_ORDER was defined to be the lowest value
   * in a given evaluation in a SSAS2000 sense.
 */
  private Calculation getScopedMaxSolveOrder() {
    // Finite state machine that determines the member with the highest
    // solve order.
    Calculation maxSolveMember = null;
    ScopedMaxSolveOrderFinderState state = ScopedMaxSolveOrderFinderState.START;
    for ( int i = 0; i < calculationCount; i++ ) {
      Calculation calculation = calculations[i];
      switch ( state ) {
        case START:
          maxSolveMember = calculation;
          if ( maxSolveMember.containsAggregateFunction() ) {
            state = ScopedMaxSolveOrderFinderState.AGG_SCOPE;
          } else if ( maxSolveMember.isCalculatedInQuery() ) {
            state = ScopedMaxSolveOrderFinderState.QUERY_SCOPE;
          } else {
            state = ScopedMaxSolveOrderFinderState.CUBE_SCOPE;
          }
          break;

        case AGG_SCOPE:
          if ( calculation.containsAggregateFunction() ) {
            if (maxSolveMember != null && expandsBefore( calculation, maxSolveMember ) ) {
              maxSolveMember = calculation;
            }
          } else if ( calculation.isCalculatedInQuery() ) {
            maxSolveMember = calculation;
            state = ScopedMaxSolveOrderFinderState.QUERY_SCOPE;
          } else {
            maxSolveMember = calculation;
            state = ScopedMaxSolveOrderFinderState.CUBE_SCOPE;
          }
          break;

        case CUBE_SCOPE:
          if ( calculation.containsAggregateFunction() ) {
            continue;
          }

          if ( calculation.isCalculatedInQuery() ) {
            maxSolveMember = calculation;
            state = ScopedMaxSolveOrderFinderState.QUERY_SCOPE;
          } else if (maxSolveMember != null &&  expandsBefore( calculation, maxSolveMember ) ) {
            maxSolveMember = calculation;
          }
          break;

        case QUERY_SCOPE:
          if ( calculation.containsAggregateFunction() ) {
            continue;
          }

          if ( calculation.isCalculatedInQuery() && maxSolveMember != null && expandsBefore( calculation, maxSolveMember )) {
              maxSolveMember = calculation;
          }
          break;
      }
    }

    return maxSolveMember;
  }

  /**
   * Returns whether a given calculation expands before another. A calculation expands before another if its solve order
   * is higher, or if its solve order is the same and its dimension ordinal is lower.
   *
   * @param calc1
   *          First calculated member or tuple
   * @param calc2
   *          Second calculated member or tuple
   * @return Whether calc1 expands before calc2
 */
  private boolean expandsBefore( Calculation calc1, Calculation calc2 ) {
    final int solveOrder1 = calc1.getSolveOrder();
    final int solveOrder2 = calc2.getSolveOrder();
    if ( solveOrder1 > solveOrder2 ) {
      return true;
    } else {
      return solveOrder1 == solveOrder2 && calc1.getHierarchyOrdinal() < calc2.getHierarchyOrdinal();
    }
  }

  final void removeCalculation( Calculation calculation, boolean reversible ) {
    for ( int i = 0; i < calculationCount; i++ ) {
      if ( calculations[i] == calculation ) {
        // overwrite this member with the end member
        --calculationCount;
        calculations[i] = calculations[calculationCount];
        assert calculations[i] != null;
        calculations[calculationCount] = null; // to allow gc

        if ( reversible && !( calculation instanceof CalculableMember ) ) {
          // Add a command to re-add the calculation.
          ensureCommandCapacity( commandCount + 2 );
          commands[commandCount++] = calculation;
          commands[commandCount++] = Command.ADD_CALCULATION;
        }
        return;
      }
    }
    throw new AssertionError( new StringBuilder("calculation ")
        .append(calculation).append(" not on stack").toString() );
  }

  @Override
public final int getIterationLength() {
    return iterationLength;
  }

  @Override
public final void setIterationLength( int iterationLength ) {
    ensureCommandCapacity( commandCount + 2 );
    commands[commandCount++] = this.iterationLength;
    commands[commandCount++] = Command.SET_ITERATION_LENGTH;
    this.iterationLength = iterationLength;
  }

  @Override
public final boolean isEvalAxes() {
    return evalAxes;
  }

  @Override
public final void setEvalAxes( boolean evalAxes ) {
    if ( evalAxes != this.evalAxes ) {
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = this.evalAxes;
      commands[commandCount++] = Command.SET_EVAL_AXES;
      this.evalAxes = evalAxes;
    }
  }

  private int checksumState() {
    int h = 0;
    h = h * 31 + Arrays.asList( currentMembers ).hashCode();
    h =
        h * 31 + new HashSet<>( Arrays.asList( calculations ).subList( 0, calculationCount ) )
            .hashCode();
    h = h * 31 + slicerMembers.hashCode();
    h = h * 31 + ( expandingMember == null ? 0 : expandingMember.hashCode() );
    h = h * 31 + ( aggregationLists == null ? 0 : aggregationLists.hashCode() );
    h =
        h * 31 + ( nonEmpty ? 0x1 : 0x2 ) + ( nativeEnabled ? 0x4 : 0x8 ) + ( firstExpanding ? 0x10 : 0x20 )
            + ( evalAxes ? 0x40 : 0x80 );
    if ( false ) {
      // Enable this code block to debug checksum mismatches.
        String msg = new StringBuilder("h=").append(h).append(": ").append(Arrays.asList( Arrays.asList( currentMembers ),
            new HashSet<>( Arrays.asList( calculations ).subList( 0, calculationCount ) ),
            expandingMember, aggregationLists, nonEmpty, nativeEnabled, firstExpanding, evalAxes )).toString();
        LOGGER.debug(msg);
    }
    return h;
  }

  @Override
  public final Map<Dimension, Set<List<Member>>> rowContext() {
    return root.rowContext;
  }

  @Override
  public final boolean narrowsByRows() {
    return narrowsByRows;
  }

  /**
   * Its own flag beside evalAxes: that one is set during the cells as well (executeStripe) and read by And/Or for
   * the short-circuit rule, so it cannot tell an axis from a formula.
   */
  @Override
  public final void setNarrowsByRows( boolean narrowsByRows ) {
    if ( narrowsByRows != this.narrowsByRows ) {
      ensureCommandCapacity( commandCount + 2 );
      commands[commandCount++] = this.narrowsByRows;
      commands[commandCount++] = Command.SET_NARROWS_BY_ROWS;
      this.narrowsByRows = narrowsByRows;
    }
  }

  /**
   * Checks if unrelated dimensions to the measure in the current context should be ignored.
   *
   * @return boolean
 */
  private enum Command {
    SET_CONTEXT( 2 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        --evaluator.commandCount;
        final CalculableMember member = (CalculableMember) evaluator.commands[--evaluator.commandCount];
        evaluator.setContext( member, false );
      }
    },
    SET_NATIVE_ENABLED( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.nativeEnabled = (Boolean) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_NON_EMPTY( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.nonEmpty = (Boolean) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_EVAL_AXES( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.evalAxes = (Boolean) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_NARROWS_BY_ROWS( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.narrowsByRows = (Boolean) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_EXPANDING( 2 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.firstExpanding = (Boolean) evaluator.commands[--evaluator.commandCount];
        evaluator.expandingMember = (Member) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_ITERATION_LENGTH( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.iterationLength = (Integer) evaluator.commands[--evaluator.commandCount];
      }
    },
    SET_CELL_READER( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        evaluator.cellReader = (CellReader) evaluator.commands[--evaluator.commandCount];
      }
    },
    CHECKSUM( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        final int value = (Integer) evaluator.commands[--evaluator.commandCount];
        final int currentState = evaluator.checksumState();
        assert value == currentState : new StringBuilder("Current checksum ").append(currentState)
            .append(" != previous checksum ").append(value).toString();
      }
    },
    ADD_CALCULATION( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        final Calculation calculation = (Calculation) evaluator.commands[--evaluator.commandCount];
        evaluator.calculations[evaluator.calculationCount++] = calculation;
      }
    },
    REMOVE_CALCULATION( 1 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        final Calculation calculation = (Calculation) evaluator.commands[--evaluator.commandCount];
        evaluator.removeCalculation( calculation, false );
      }
    },
    SAVEPOINT( 0 ) {
      @Override
      void execute( EvaluatorImpl evaluator ) {
        // nothing to do; command is just a marker
      }
    };

    public final int width;

    Command( int argCount ) {
      this.width = argCount + 1;
    }

    abstract void execute( EvaluatorImpl evaluator );
  }


  // ---- what only a provider can answer ------------------------------------




}
