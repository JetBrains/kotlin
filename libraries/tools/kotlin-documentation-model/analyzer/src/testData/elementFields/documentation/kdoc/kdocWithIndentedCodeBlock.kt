// MODULE: main
// FILE: sample/TestForCodeInDocs.kt
package sample

/**
 * Utility for building a String that represents an XML document.
 * The XmlBlob object is immutable and the passed values are copied where it makes sense.
 *
 * Note the XML Declaration is not output as part of the XmlBlob
 *
 * 
 *    val soapAttrs = attrs("soap-env" to "http://www.w3.org/2001/12/soap-envelope",
 *        "soap-env:encodingStyle" to "http://www.w3.org/2001/12/soap-encoding")
 *    val soapXml = node("soap-env:Envelope", soapAttrs,
 *        node("soap-env:Body", attrs("xmlns:m" to "http://example"),
 *            node("m:GetExample",
 *                node("m:GetExampleName", "BasePair")
 *            )
 *        )
 *    )
 *
 *
 */
class TestForCodeInDocs {
}
