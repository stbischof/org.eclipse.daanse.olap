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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.discover.csdl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmPackage;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TSchema;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.util.EdmResourceImpl;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLHelper;
import org.eclipse.emf.ecore.xmi.XMLResource;

/**
 * Serializes a CSDL schema to the document string DISCOVER_CSDL_METADATA
 * answers with.
 * <p>
 * The Edmx model it writes is the xmla repository's own
 * ({@code model.csdl.v2}), but this class lives here, beside the emitters that
 * fill that model from a backend's cubes. Serializing is the last step of
 * emitting and has no other caller: the one use of it is the tail of
 * {@code OtherDiscover.csdlMetaData}.
 */
public final class CsdlDocuments {

    private CsdlDocuments() {
        // static access only
    }

    public static String asString(TSchema schema) {
        try {
            return serializeToXml(schema);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String serializeToXml(EObject eObject) throws IOException {
        ResourceSetImpl resourceSet = new ResourceSetImpl();
        resourceSet.getPackageRegistry().put(EdmPackage.eNS_URI, EdmPackage.eINSTANCE);
        resourceSet.getPackageRegistry().put(BiPackage.eNS_URI, BiPackage.eINSTANCE);

        Resource resource = new UnprefixedEdmResource(URI.createURI("temp.xml"));
        resourceSet.getResources().add(resource);
        resource.getContents().add(eObject);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Map<String, Object> options = new HashMap<>();
        // The names of the elements and attributes, as the schema of the document gives them.
        options.put(XMLResource.OPTION_EXTENDED_META_DATA, Boolean.TRUE);
        options.put(XMLResource.OPTION_USE_ENCODED_ATTRIBUTE_STYLE, Boolean.TRUE);
        options.put(XMLResource.OPTION_ENCODING, "UTF-8");
        options.put(XMLResource.OPTION_FORMATTED, Boolean.TRUE);
        options.put(XMLResource.OPTION_SCHEMA_LOCATION, Boolean.TRUE);
        // No XML declaration: this document does not travel on its own, it is written
        // into the METADATA column of a rowset row. A nested <?xml ...?> is not a
        // detail a parser forgives - it is an illegal processing instruction target,
        // and the whole answer is rejected with "Illegal processing instruction target
        // (\"xml\")" before a client sees any of it.
        options.put(XMLResource.OPTION_DECLARE_XML, Boolean.FALSE);

        resource.save(baos, options);

        resource.getContents().clear();
        resourceSet.getResources().remove(resource);

        return baos.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes EDM as the default namespace, {@code <EntityType>} and not {@code <edm:EntityType>}, as [MS-CSDLBI] shows
     * the document and Analysis Services sends it. DAX Studio finds the entity types and their keys by the name with
     * its prefix, and shows no table of a document that prefixes them.
     */
    private static final class UnprefixedEdmResource extends EdmResourceImpl {

        private UnprefixedEdmResource(URI uri) {
            super(uri);
        }

        @Override
        protected XMLHelper createXMLHelper() {
            XMLHelper helper = super.createXMLHelper();
            helper.getPrefixToNamespaceMap().put("", EdmPackage.eNS_URI);
            return helper;
        }
    }
}
