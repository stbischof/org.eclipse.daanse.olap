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
package org.eclipse.daanse.olap.xmla.connector.embedded.csdl;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlDocuments;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlEmitterImpl;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlRequest;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.CsdlVersion;
import org.eclipse.daanse.olap.xmla.connector.discover.csdl.LocalePolicy;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.BasicExtendedMetaData;
import org.eclipse.emf.ecore.util.ExtendedMetaData;
import org.junit.jupiter.api.Test;

/**
 * Several clients ask for the CSDL of a cube at once, the first time in the server's life: each gets the same
 * document, and none of them made up a package in the metadata every thread shares. Each round loads the classes
 * anew, so that every round is a first time.
 */
class CsdlFromSeveralThreadsAtOnceTest {

    static final int ROUNDS = 3;
    static final int CLIENTS = 16;

    @Test
    void everyClientGetsTheSameDocument() throws Exception {
        URL[] classPath = classPath();
        for (int round = 0; round < ROUNDS; round++) {
            ClassLoader previous = Thread.currentThread().getContextClassLoader();
            try (URLClassLoader fresh = new URLClassLoader(classPath, ClassLoader.getPlatformClassLoader())) {
                Thread.currentThread().setContextClassLoader(fresh);
                @SuppressWarnings("unchecked")
                List<String> answers = (List<String>) fresh.loadClass(AtOnce.class.getName())
                        .getMethod("answers", int.class).invoke(null, CLIENTS);
                assertThat(answers).as("round %d: the answers of %d clients at once", round, CLIENTS)
                        .hasSize(CLIENTS).allSatisfy(answer -> assertThat(answer).contains("EntitySet")
                                .contains("bi:Version=\"2.0\"").contains("xmlns:bi=\"" + BiPackage.eNS_URI + "\""))
                        .containsOnly(answers.get(0));
                assertThat(fresh.loadClass(AtOnce.class.getName()).getMethod("sharedDemandsOfTheBiNamespace")
                        .invoke(null)).as("round %d: packages the shared metadata made up for the BI namespace", round)
                        .isEqualTo(0);
            } finally {
                Thread.currentThread().setContextClassLoader(previous);
            }
        }
    }

    /** The test's class path, as the build gives it to the test. */
    private static URL[] classPath() throws Exception {
        String path = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        List<URL> urls = new ArrayList<>();
        for (String entry : path.split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                urls.add(new File(entry).toURI().toURL());
            }
        }
        return urls.toArray(URL[]::new);
    }

    /** Loaded anew in each round: a small cube, and its CSDL emitted by several clients released together. */
    public static final class AtOnce {

        private static final CatalogDef BORNHOLM = Olap.catalog("Bornholm").cube("Ferries", c -> c
                .dimension("Harbour", d -> d.hierarchy(h -> h.level("Town").level("Harbour")))
                .measure("Passengers")).build();

        private AtOnce() {
        }

        /**
         * The packages the shared {@link ExtendedMetaData#INSTANCE} made up for the namespace of the BI annotations:
         * it registers such a package before it gives it its document root, and a client on another thread that
         * asks in between fails, or a map of the registry breaks under puts of several at once.
         */
        public static int sharedDemandsOfTheBiNamespace() {
            int demanded = 0;
            for (EPackage demand : ((BasicExtendedMetaData) ExtendedMetaData.INSTANCE).demandedPackages()) {
                if (BiPackage.eNS_URI.equals(demand.getNsURI())) {
                    demanded++;
                }
            }
            return demanded;
        }

        /** The document each client got, or what it failed with, in the order of the clients. */
        public static List<String> answers(int clients) throws Exception {
            try (World world = World.of(BORNHOLM, store -> store.fact("Ferries")
                    .at("Harbour", "Rønne", "Rønne Havn").value("Passengers", 1200).add())) {
                CatalogReader reader = world.reader();
                CsdlRequest request = new CsdlRequest(CsdlVersion.V2_0, Optional.of("Ferries"),
                        new LocalePolicy.ServerDefault(Locale.GERMANY));
                CyclicBarrier together = new CyclicBarrier(clients);
                ExecutorService pool = Executors.newFixedThreadPool(clients);
                try {
                    List<Future<String>> asked = new ArrayList<>();
                    for (int c = 0; c < clients; c++) {
                        asked.add(pool.submit(() -> {
                            together.await();
                            try {
                                return CsdlDocuments.asString(new CsdlEmitterImpl().emit(reader, request));
                            } catch (RuntimeException failed) {
                                return "failed: " + failed;
                            }
                        }));
                    }
                    List<String> answers = new ArrayList<>();
                    for (Future<String> one : asked) {
                        answers.add(one.get());
                    }
                    return answers;
                } finally {
                    pool.shutdownNow();
                }
            }
        }
    }
}
