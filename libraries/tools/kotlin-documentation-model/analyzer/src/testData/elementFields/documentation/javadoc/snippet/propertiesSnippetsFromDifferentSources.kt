// TODO KT-92988: external snippet text is empty
// MODULE: main
// SAMPLE_ROOTS: snippets
// FILE: example/Test.java
package example;

/**
 * Inline properties snippet:
 * {@snippet lang="properties" :
 * # inline properties
 * app.name=MyApp
 * app.version=1.0.0
 * }
 *
 * External snippet from snippet-files:
 * {@snippet lang="properties" file="app.properties"}
 *
 * External snippet from sample roots:
 * {@snippet lang="properties" file="config.properties" region="config"}
 */
public class Test {}

// FILE: example/snippet-files/app.properties
// SKIP_FILE_NAME_VALIDATION
# snippet-files properties
db.host=localhost
db.port=5432

// FILE: snippets/config.properties
// SKIP_FILE_NAME_VALIDATION
# @start region="config"
local.timezone=PST
local.zip=94123
local.area-code=415
# @end
