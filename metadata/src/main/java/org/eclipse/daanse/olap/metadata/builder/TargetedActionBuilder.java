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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.metadata.model.ActionDef;

/**
 * What a standard and a report action share: where they are offered, on which condition, how their caption is
 * written and when a client runs them.
 */
public abstract sealed class TargetedActionBuilder<B extends TargetedActionBuilder<B>> extends ElementBuilder<B>
        permits TargetedActionBuilder.Standard, TargetedActionBuilder.Report {

    ActionDef.Target target = ActionDef.Target.cube();
    String condition;
    boolean captionIsMdx;
    ActionDef.Invocation invocation = ActionDef.Invocation.INTERACTIVE;

    TargetedActionBuilder(String name) {
        super(name);
    }

    /**
     * Offered on the elements {@code targets} name, or on their members (the {@code *_MEMBERS} kinds): on any of them,
     * as SSAS offers an AttributeMembers action on every level built from the attribute.
     */
    public B on(ActionDef.TargetType type, String... targets) {
        this.target = new ActionDef.Target(type, targets == null ? null : Arrays.asList(targets));
        return self();
    }

    /** Offered only where this MDX condition holds. */
    public B when(String mdx) {
        this.condition = mdx;
        return self();
    }

    /** A caption that MDX computes where the action is offered. */
    public B captionMdx(String mdx) {
        caption(mdx);
        this.captionIsMdx = true;
        return self();
    }

    public B invocation(ActionDef.Invocation invocation) {
        this.invocation = invocation;
        return self();
    }

    abstract ActionDef build();

    /**
     * Builds a standard action, as in
     * {@code c.standardAction("Map", a -> a.on(LEVEL_MEMBERS, "[Geo].[Geo].[City]").url("\"https://maps/\" + [Geo].CurrentMember.Name"))}.
     */
    public static final class Standard extends TargetedActionBuilder<Standard> {

        private ActionDef.ContentType type = ActionDef.ContentType.URL;
        private String expression;
        private String application;

        Standard(String name) {
            super(name);
        }

        /** The MDX that computes the content, and what the content is. */
        public Standard content(ActionDef.ContentType type, String mdx) {
            this.type = type;
            this.expression = mdx;
            return this;
        }

        /** A URL that the MDX computes. */
        public Standard url(String mdx) {
            return content(ActionDef.ContentType.URL, mdx);
        }

        /** What runs a proprietary action. */
        public Standard application(String application) {
            this.application = application;
            return this;
        }

        @Override
        ActionDef.Standard build() {
            return new ActionDef.Standard(name, target, condition, type, expression, captionIsMdx, application,
                    invocation, info());
        }
    }

    /**
     * Builds a report action, as in
     * {@code c.reportAction("Sales", a -> a.on(LEVEL_MEMBERS, "[Product].[Product].[Category]").server("localhost").path("ReportServer?/Sales").parameter("Category", "UrlEscapeFragment([Product].CurrentMember.UniqueName)"))}.
     */
    public static final class Report extends TargetedActionBuilder<Report> {

        private String server;
        private String path;
        private final List<ActionDef.Parameter> parameters = new ArrayList<>();
        private final List<ActionDef.Parameter> formatParameters = new ArrayList<>();

        Report(String name) {
            super(name);
        }

        public Report server(String server) {
            this.server = server;
            return this;
        }

        public Report path(String path) {
            this.path = path;
            return this;
        }

        /** A report parameter whose value the MDX computes. */
        public Report parameter(String name, String mdx) {
            parameters.add(new ActionDef.Parameter(name, mdx));
            return this;
        }

        /** A format parameter with a fixed text, as rs:Command=Render. */
        public Report formatParameter(String name, String text) {
            formatParameters.add(new ActionDef.Parameter(name, text));
            return this;
        }

        @Override
        ActionDef.Report build() {
            return new ActionDef.Report(name, target, condition, server, path, parameters, formatParameters,
                    captionIsMdx, invocation, info());
        }
    }
}
