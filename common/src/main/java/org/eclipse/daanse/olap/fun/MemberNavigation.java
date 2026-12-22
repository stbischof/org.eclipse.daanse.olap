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

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.exceptions.CousinHierarchyMismatchException;
import org.eclipse.daanse.olap.fun.sort.Sorter;
import org.eclipse.daanse.olap.util.ConcatenableList;

/**
 * Ways from a member to others: its ancestors and cousins, the periods to a date, a range of members, the members
 * of a level or a hierarchy and the non-empty children, ordered as siblings and with what a role or a calculation hides
 * left out.
 */
public final class MemberNavigation {

    private MemberNavigation() {
    }

    private final static String memberNotInLevelHierarchy = "The member ''{0}'' is not in the same hierarchy as the level ''{1}''.";

  /**
   * Adds every element of {@code right} which is not in {@code set} to both {@code set} and {@code left}.
 */
  public static void addUnique(
    TupleList left,
    TupleList right,
    Set<List<Member>> set ) {
    assert left != null;
    assert right != null;
    if ( right.isEmpty() ) {
      return;
    }
    for ( int i = 0, n = right.size(); i < n; i++ ) {
      List<Member> o = right.get( i );
      if ( set.add( o ) ) {
        left.add( o );
      }
    }
  }

  static List<Member> addMembers(
    final CatalogReader schemaReader,
    final List<Member> members,
    final Hierarchy hierarchy) {
    // only add accessible levels
    for ( Level level : schemaReader.getHierarchyLevels( hierarchy ) ) {
      addMembers( schemaReader, members, level );
      // Mondrian's one parent-child level holds every member below it; a hierarchy that shows a level per depth
      // holds one depth per level, the next level parent-child again, so the walk goes on
      if ( level.isParentChild()
          && ( level.getChildLevel() == null || !level.getChildLevel().isParentChild() ) ) {
          break;
      }
    }
    return members;
  }

  static List<Member> addMembers(
    CatalogReader schemaReader,
    List<Member> members,
    Level level) {
    List<Member> levelMembers = schemaReader.getLevelMembers( level, true );
    members.addAll( levelMembers );
    return members;
  }

  /**
   * Removes every member from a list which is calculated. The list must not be null, and must consist only of members.
   *
   * @param memberList Member list
   * @return List of non-calculated members
 */
  static List<Member> removeCalculatedMembers( List<Member> memberList ) {
    List<Member> clone = new ArrayList<>();
    for ( Member member : memberList ) {
      if ( member.isCalculated()
        && !member.isParentChildPhysicalMember() ) {
        continue;
      }
      clone.add( member );
    }
    return clone;
  }

  /**
   * Removes every tuple from a list which is calculated. The list must not be null, and must consist only of members.
   *
   * @param memberList Member list
   * @return List of non-calculated members
 */
  public static TupleList removeCalculatedMembers( TupleList memberList ) {
    if ( memberList.getArity() == 1 ) {
      return new UnaryTupleList(
        removeCalculatedMembers(
          memberList.slice( 0 ) ) );
    } else {
      final TupleList clone = memberList.copyList( memberList.size() );
      outer:
      for ( List<Member> members : memberList ) {
        for ( Member member : members ) {
          if ( member.isCalculated()
            && !member.isParentChildPhysicalMember() ) {
            continue outer;
          }
        }
        clone.add( members );
      }
      return clone;
    }
  }

  /**
   * Returns whether {@code m0} is an ancestor of {@code m1}.
   *
   * @param strict if true, a member is not an ancestor of itself
 */
  public static boolean isAncestorOf( Member m0, Member m1, boolean strict ) {
    if ( strict ) {
      if ( m1 == null ) {
        return false;
      }
      m1 = m1.getParentMember();
    }
    // Ancestry is a question about positions in a hierarchy, and a member worked out over others -- what a
    // role rolls up, a visual total -- stands at the position of the member it shows. Whether either side
    // happens to be dressed as such a stand-in says nothing about ancestry, so both are read as what they
    // show. Under a role this is not a nicety: a role wraps the members that have descendants it hides and
    // leaves the others alone, so a chain holds both kinds at once.
    final Member sought = m0 == null ? null : m0.shows();
    while ( m1 != null ) {
      if ( m1.shows().equals( sought ) ) {
        return true;
      }
      m1 = m1.getParentMember();
    }
    return false;
  }

  public static List<Member> periodsToDate(
    Evaluator evaluator,
    Level level,
    Member member ) {
    if ( member == null ) {
      member = evaluator.getContext( level.getHierarchy() );
    }
    Member m = member;
    while ( m != null ) {
      if ( m.getLevel() == level ) {
        break;
      }
      m = m.getParentMember();
    }
    // If m == null, then "level" was lower than member's level.
    // periodsToDate([Time].[Quarter], [Time].[1997] is valid,
    //  but will return an empty List
    List<Member> members = new ArrayList<>();
    if ( m != null ) {
      // e.g. m is [Time].[1997] and member is [Time].[1997].[Q1].[3]
      // we now have to make m to be the first member of the range,
      // so m becomes [Time].[1997].[Q1].[1]
      CatalogReader reader = evaluator.getCatalogReader();
      m = Util.getFirstDescendantOnLevel( reader, m, member.getLevel() );
      // the range runs on the level of its two bounds, not on the period level; the member itself lies below the
      // period, so a first member on its level exists
      reader.getMemberRange( member.getLevel(), m == null ? member : m, member, members );
    }
    return members;
  }

  public static List<Member> memberRange(
    Evaluator evaluator,
    Member startMember,
    Member endMember ) {
    final Level level = startMember.getLevel();
    Util.assertTrue( level == endMember.getLevel() );
    List<Member> members = new ArrayList<>();
    evaluator.getCatalogReader().getMemberRange(
      level, startMember, endMember, members );

    if ( members.isEmpty() ) {
      // The result is empty, so maybe the members are reversed. This is
      // cheaper than comparing the members before we call getMemberRange.
      evaluator.getCatalogReader().getMemberRange(
        level, endMember, startMember, members );
    }
    return members;
  }

  /**
   * Returns the member under ancestorMember having the same relative position under member's parent.
   * For exmaple, cousin([Feb 2001], [Q3 2001]) is [August 2001].
   *
   * @param schemaReader   The reader to use
   * @param member         The member for which we'll find the cousin.
   * @param ancestorMember The cousin's ancestor.
   * @return The child of {@code ancestorMember} in the same position under {@code ancestorMember} as {@code member} is
   * under its parent.
 */
  public static Member cousin(
    CatalogReader schemaReader,
    Member member,
    Member ancestorMember ) {
    if ( ancestorMember.isNull() ) {
      return ancestorMember;
    }
    if ( member.getHierarchy() != ancestorMember.getHierarchy() ) {
      throw new CousinHierarchyMismatchException(
        member.getUniqueName(), ancestorMember.getUniqueName() );
    }
    if ( member.getLevel().getDepth()
      < ancestorMember.getLevel().getDepth() ) {
      return member.getHierarchy().getNullMember();
    }

    Member cousin = cousin2( schemaReader, member, ancestorMember );
    if ( cousin == null ) {
      cousin = member.getHierarchy().getNullMember();
    }

    return cousin;
  }

  private static Member cousin2(
    CatalogReader schemaReader,
    Member member1,
    Member member2 ) {
    if ( member1.getLevel() == member2.getLevel() ) {
      return member2;
    }
    Member uncle =
      cousin2( schemaReader, member1.getParentMember(), member2 );
    if ( uncle == null ) {
      return null;
    }
    int ordinal = Util.getMemberOrdinalInParent( schemaReader, member1 );
    List<Member> cousins = schemaReader.getMemberChildren( uncle );
    if ( cousins.size() <= ordinal ) {
      return null;
    }
    return cousins.get( ordinal );
  }

  /**
   * Returns the ancestor of {@code member} at the given level or distance. It is assumed that any error checking
   * required has been done prior to calling this function.
   *
   * This method takes into consideration the fact that there
   * may be intervening hidden members between {@code member} and the ancestor. If {@code targetLevel} is not null, then
   * the method will only return a member if the level at {@code distance} from the member is actually the {@code
   * targetLevel} specified.
   *
   * @param evaluator   The evaluation context
   * @param member      The member for which the ancestor is to be found
   * @param distance    The distance up the chain the ancestor is to be found.
   * @param targetLevel The desired targetLevel of the ancestor. If {@code null}, then the distance completely
   *                    determines the desired ancestor.
   * @return The ancestor member, or {@code null} if no such ancestor exists.
 */
  public static Member ancestor(
    Evaluator evaluator,
    Member member,
    int distance,
    Level targetLevel ) {
    if ( ( targetLevel != null )
      && ( member.getHierarchy() != targetLevel.getHierarchy() ) ) {
      throw new OlapRuntimeException(MessageFormat.format(memberNotInLevelHierarchy,
        member.getUniqueName(), targetLevel.getUniqueName() ));
    }

    if ( distance == 0 ) {
      // Shortcut if there's nowhere to go.
      return member;
    } else if ( distance < 0 ) {
      // Can't go backwards.
      return member.getHierarchy().getNullMember();
    }

    final List<Member> ancestors = new ArrayList<>();
    final CatalogReader schemaReader = evaluator.getCatalogReader();
    schemaReader.getMemberAncestors( member, ancestors );

    Member result = member.getHierarchy().getNullMember();

    searchLoop:
    for ( int i = 0; i < ancestors.size(); i++ ) {
      final Member ancestorMember = ancestors.get( i );

      if ( targetLevel != null ) {
        if ( ancestorMember.getLevel() == targetLevel ) {
          if ( schemaReader.isVisible( ancestorMember ) ) {
            result = ancestorMember;
            break;
          } else {
            result = member.getHierarchy().getNullMember();
            break;
          }
        }
      } else {
        if ( schemaReader.isVisible( ancestorMember ) ) {
          distance--;

          // Make sure that this ancestor is really on the right
          // targetLevel. If a targetLevel was specified and at least
          // one of the ancestors was hidden, this this algorithm goes
          // too far up the ancestor list. It's not a problem, except
          // that we need to check if it's happened and return the
          // hierarchy's null member instead.
          //
          // For example, consider what happens with
          // Ancestor([Store].[Israel].[Haifa], [Store].[Store
          // State]).  The distance from [Haifa] to [Store State] is
          // 1, but that lands us at the country targetLevel, which is
          // clearly wrong.
          if ( distance == 0 ) {
            result = ancestorMember;
            break;
          }
        }
      }
    }

    return result;
  }

  /**
   * Compares two members which are known to have the same parent.
   *
   * First, compare by ordinal. This is only valid now we know they're siblings, because ordinals are only unique within
   * a parent. If the dimension does not use ordinals, both ordinals will be -1.
   *
   * If the ordinals do not differ, compare using regular member
   * comparison.
   *
   * @param m1 First member
   * @param m2 Second member
   * @return -1 if m1 collates less than m2, 1 if m1 collates after m2, 0 if m1 == m2.
 */
  public static int compareSiblingMembers( Member m1, Member m2 ) {
    // calculated members collate after non-calculated
    final boolean calculated1 = m1.isCalculatedInQuery();
    final boolean calculated2 = m2.isCalculatedInQuery();
    if ( calculated1 ) {
      if ( !calculated2 ) {
        return 1;
      }
    } else {
      if ( calculated2 ) {
        return -1;
      }
    }
    final Comparable k1 = m1.getOrderKey();
    final Comparable k2 = m2.getOrderKey();
    if ( ( k1 != null ) && ( k2 != null ) ) {
      return k1.compareTo( k2 );
    } else {
      final int ordinal1 = m1.getOrdinal();
      final int ordinal2 = m2.getOrdinal();
      if ( ordinal1 == ordinal2 ) {
        return m1.compareTo(m2);
      } else {
        return (ordinal1 < ordinal2) ? -1 : 1;
      }
    }
  }

  public static List<Member> getNonEmptyMemberChildren(
    Evaluator evaluator,
    Member member ) {
    CatalogReader sr = evaluator.getCatalogReader();
    if ( evaluator.isNonEmpty() ) {
      return sr.getMemberChildren( member, evaluator );
    } else {
      // without NON EMPTY the children are read whole and narrowed by the row context here (auto-exists): the
      // read with the evaluator would narrow them by the facts in the SQL family, and the rows are not the facts
      return RowNarrowing.narrow( sr.getMemberChildren( member ), evaluator );
    }
  }

  public static Map<Member, AccessMember> getNonEmptyMemberChildrenWithDetails(
    Evaluator evaluator, Member member ) {
    CatalogReader sr = evaluator.getCatalogReader();
    if ( evaluator.isNonEmpty() ) {
      return (Map<Member, AccessMember>)
        sr.getMemberChildrenWithDetails( member, evaluator );
    } else {
      return (Map<Member, AccessMember>)
        sr.getMemberChildrenWithDetails( member, null );
    }
  }

  /**
   * Returns members of a level which are not empty (according to the criteria expressed by the evaluator).
   *
   * @param evaluator          Evaluator, determines non-empty criteria
   * @param level              Level
   * @param includeCalcMembers Whether to include calculated members
 */
  static List<Member> getNonEmptyLevelMembers(
    final Evaluator evaluator,
    final Level level,
    final boolean includeCalcMembers ) {
    CatalogReader sr = evaluator.getCatalogReader();
    if ( evaluator.isNonEmpty() ) {
      List<Member> members = sr.getLevelMembers( level, evaluator );
      if ( includeCalcMembers ) {
        return Util.addLevelCalculatedMembers( sr, level, members );
      }
      return members;
    }
    // an axis or a named set reads the level narrowed by the row context (auto-exists)
    return RowNarrowing.narrow( sr.getLevelMembers( level, includeCalcMembers ), evaluator );
  }

  public static TupleList levelMembers(
    final Level level,
    final Evaluator evaluator,
    final boolean includeCalcMembers ) {
    List<Member> memberList =
      getNonEmptyLevelMembers( evaluator, level, includeCalcMembers );
    TupleList tupleList;
    if ( !includeCalcMembers ) {
      memberList = removeCalculatedMembers( memberList );
    }
    final List<Member> memberListClone = new ArrayList<>( memberList );
    tupleList = new UnaryTupleList( memberListClone );
    return Sorter.hierarchizeTupleList( tupleList, false );
  }

  public static TupleList hierarchyMembers(
    Hierarchy hierarchy,
    Evaluator evaluator,
    final boolean includeCalcMembers ) {
    TupleList tupleList = new UnaryTupleList();
    final List<Member> memberList = tupleList.slice( 0 );
    if ( evaluator.isNonEmpty() ) {
      // Allow the SQL generator to generate optimized SQL since we know
      // we're only interested in non-empty members of this level.
      for ( Level level : hierarchy.getLevels() ) {
        List<Member> members =
          getNonEmptyLevelMembers(
            evaluator, level, includeCalcMembers );
        memberList.addAll( members );
      }
    } else {
      final List<Member> memberList1 = RowNarrowing.narrow( addMembers(
        evaluator.getCatalogReader(),
        new ConcatenableList<>(),
        hierarchy), evaluator );
      if ( includeCalcMembers ) {
        memberList.addAll( memberList1 );
      } else {
        // Same effect as calling removeCalculatedMembers(tupleList)
        // but one fewer copy of the list.
        for ( Member member1 : memberList1 ) {
          if ( !member1.isCalculated()
            || member1.isParentChildPhysicalMember() ) {
            memberList.add( member1 );
          }
        }
      }
    }
    return Sorter.hierarchizeTupleList( tupleList, false );
  }
}
