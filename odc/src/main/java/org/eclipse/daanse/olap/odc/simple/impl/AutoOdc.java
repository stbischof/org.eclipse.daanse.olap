/*
* Copyright (c) 2025 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*   SmartCity Jena - initial
*/
package org.eclipse.daanse.olap.odc.simple.impl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.odc.api.OdcCreator;
import org.eclipse.daanse.olap.odc.simple.api.Constants;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Designate(ocd = AutOdcConfig.class, factory = true)
@Component(configurationPid = Constants.AUTO_ODC_PID, immediate = true)
public class AutoOdc {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(AutoOdc.class);
    private ExecutorService newVirtualThreadPerTaskExecutor = Executors.newVirtualThreadPerTaskExecutor();

    private OdcCreator odcCreator;
    private Path outputBasePath;

    @Activate
    public AutoOdc(AutOdcConfig autOdcConfig, @Reference OdcCreator odcCreator) {
        String outputBase = autOdcConfig.outputBasePath();
        outputBasePath = Path.of(outputBase);
        this.odcCreator = odcCreator;
    }

    @Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
    public void bindContext(Context<?> context) throws Exception {
        // a name never leaves the base directory: path separators, colons and.. become _
        Path path = outputBasePath.resolve(fileSafe(context.getName()));
        Files.createDirectories(path);

        newVirtualThreadPerTaskExecutor.execute(() -> write(context, path));
    }

    /**
     * Writes the catalog's files over a connection with the default role, which is closed afterwards. A cube
     * whose file fails is logged by name, and the next cube is still written; the text is UTF-8 whatever the
     * platform's charset.
     */
    private void write(Context<?> context, Path path) {
        Connection connection;
        try {
            connection = context.getConnectionWithDefaultRole();
        } catch (RuntimeException failed) {
            LOGGER.error("Auto ODC generation for {} failed: no connection", context.getName(), failed);
            return;
        }
        try {
            Catalog catalog = connection.getCatalog();
            writeFile(path.resolve("catalog.odc"), odcCreator.createCatalogOdc(catalog), "catalog " + catalog.getName());

            for (Cube cube : catalog.getCubes()) {
                String cubeFile = fileSafe(cube.getName());
                try {
                    writeFile(path.resolve("cube_plain_" + cubeFile + ".odc"), odcCreator.createCubeOdc(cube),
                            "cube " + cube.getName());
                    writeFile(path.resolve("cube_measures_" + cubeFile + ".odc"),
                            odcCreator.createMdxOdcWithAllMeasures(cube), "cube " + cube.getName());
                } catch (RuntimeException failed) {
                    LOGGER.error("Auto ODC generation failed for cube {}", cube.getName(), failed);
                }
            }
        } catch (RuntimeException failed) {
            LOGGER.error("Auto ODC generation failed for {}", context.getName(), failed);
        } finally {
            connection.close();
        }
    }

    private static void writeFile(Path file, String text, String what) {
        try {
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("Auto ODC generation failed for {}: {}", what, file, e);
        }
    }

    /** A name as a file name inside the base directory. */
    static String fileSafe(String name) {
        String safe = name == null ? "_" : name.replace("..", "_").replace('/', '_').replace('\\', '_')
                .replace(':', '_');
        return safe.isBlank() ? "_" : safe;
    }

    /** Ends the background writer; files written so far stay. */
    @Deactivate
    public void deactivate() {
        newVirtualThreadPerTaskExecutor.shutdownNow();
    }

    public void unbindContext(Context<?> context, Map<String, Object> props) throws Exception {
        // here that we do not recreate class when a context leave
    }

}
