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
package org.eclipse.daanse.olap.query;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.exceptions.MdxChildObjectNotFoundException;
import org.eclipse.daanse.olap.query.IdentifierParser.Builder;

/**
 * Members, tuples and lists of them read from the text of their names, as StrToMember, StrToTuple and StrToSet
 * read them: a name the cube does not have, or text after the last name, fails.
 */
public final class NamesFromText {

    private NamesFromText() {
    }

  public static TupleList parseTupleList(
    Evaluator evaluator,
    String string,
    List<Hierarchy> hierarchies ) {
    final ResolvingIdentifierParser.TupleListBuilder builder =
      new ResolvingIdentifierParser.TupleListBuilder(
        evaluator.getCatalogReader(),
        evaluator.getCube(),
        hierarchies );
    ResolvingIdentifierParser.parseTupleList( builder, string );
    return builder.tupleList;
  }

  /**
   * Parses a tuple, of the form '(member, member, ...)'. There must be precisely one member for each hierarchy.
   *
   * @param evaluator   Evaluator, provides a {@link org.eclipse.daanse.olap.api.CatalogReader} and {@link org.eclipse.daanse.olap.api.element.Cube}
   * @param string      String to parse
   * @param i           Position to start parsing in string
   * @param members     Output array of members
   * @param hierarchies Hierarchies of the members
   * @return Position where parsing ended in string
 */
  private static int parseTuple(
    final Evaluator evaluator,
    String string,
    int i,
    final Member[] members,
    List<Hierarchy> hierarchies ) {
    final Builder builder =
      new ResolvingIdentifierParser.TupleBuilder(
        evaluator.getCatalogReader(),
        evaluator.getCube(),
        hierarchies ) {
        @Override
		public void tupleComplete() {
          super.tupleComplete();
          memberList.toArray( members );
        }
      };
    return ResolvingIdentifierParser.parseTuple( builder, string, i );
  }

  /**
   * Parses a tuple, such as "([Gender].[M], [Marital Status].[S])".
   *
   * @param evaluator   Evaluator, provides a {@link org.eclipse.daanse.olap.api.catalog.CatalogReader} and {@link org.eclipse.daanse.olap.api.element.Cube}
   * @param string      String to parse
   * @param hierarchies Hierarchies of the members
   * @return Tuple represented as array of members
 */
  public static Member[] parseTuple(
    Evaluator evaluator,
    String string,
    List<Hierarchy> hierarchies ) {
    final Member[] members = new Member[ hierarchies.size() ];
    int end = parseTuple( evaluator, string, 0, members, hierarchies );
    nothingAfter( string, end );
    if ( NullSemantics.tupleContainsNullMember( members ) ) {
      return null;
    }
    return members;
  }

  public static List<Member> parseMemberList(
    Evaluator evaluator,
    String string,
    Hierarchy hierarchy ) {
    ResolvingIdentifierParser.MemberListBuilder builder =
      new ResolvingIdentifierParser.MemberListBuilder(
        evaluator.getCatalogReader(),
        evaluator.getCube(),
        hierarchy );
    ResolvingIdentifierParser.parseMemberList( builder, string );
    return builder.memberList;
  }

  private static int parseMember(
    Evaluator evaluator,
    String string,
    int i,
    final Member[] members,
    Hierarchy hierarchy ) {
    ResolvingIdentifierParser.MemberListBuilder builder =
      new ResolvingIdentifierParser.MemberListBuilder(
        evaluator.getCatalogReader(), evaluator.getCube(), hierarchy ) {
        @Override
        public void memberComplete() {
          // a member that ends in a key keeps its key segments, so a key of several parts names the member
          flushSubSegments();
          members[ 0 ] = resolveMember( hierarchyList.get( 0 ) );
          segmentList.clear();
        }
      };
    return ResolvingIdentifierParser.parseMember( builder, string, i );
  }

  public static Member parseMember(
    Evaluator evaluator, String string, Hierarchy hierarchy ) {
    Member[] members = { null };
    int end = parseMember( evaluator, string, 0, members, hierarchy );
    nothingAfter( string, end );
    final Member member = members[ 0 ];
    if ( member == null ) {
      throw new MdxChildObjectNotFoundException(
        string, evaluator.getCube().getQualifiedName() );
    }
    return member;
  }

  /**
   * Returns whether an expression is worth wrapping in "Cache( ... )".
   *
   * @param exp Expression
   * @return Whether worth caching
 */
  /**
   * Text after a member or a tuple is an error, not something to drop: StrToMember("[A].[B] junk") does not
   * name [A].[B].
   */
  private static void nothingAfter( String string, int end ) {
    if ( end >= 0 && end < string.length() && !string.substring( end ).isBlank() ) {
      throw new OlapRuntimeException( "Unexpected text after the member or tuple in '" + string + "': '"
        + string.substring( end ).trim() + "'" );
    }
  }
}
