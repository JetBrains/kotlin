// COMPILATION_ERRORS

package foo.bar.goo

import /** [A.] */ foo.bar
import foo./** [A.] */baz
import foo.bar /** [A.] */ as qux
import foo.bar as /** [A.] */ qux
import foo /** [A.] */ .*
import /** [A] */ foo.bar
import /* [A.] */ foo.bar
import /** [A.] */ foo.
import foo.bar /** [A.] */
