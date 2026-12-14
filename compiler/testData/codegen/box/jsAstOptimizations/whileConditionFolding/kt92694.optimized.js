function firstShortFor(xs) {
  var inductionVariable = 0;
  var last = xs.length;
  if (inductionVariable < last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var x = xs[i];
      if (x.length === 1) {
        return x;
      }
    }
     while (!(x == null) && inductionVariable < last);
  return null;
}
function firstShortDoWhile(xs) {
  var i = 0;
  do {
    var _unary__edvuaz = i;
    i = _unary__edvuaz + 1 | 0;
    var x = xs[_unary__edvuaz];
    if (x.length === 1) {
      return x;
    }
  }
   while (!(x == null) && i < xs.length);
  return null;
}
function firstShortForWithNestedIf(xs, stop) {
  var inductionVariable = 0;
  var last = xs.length;
  if (inductionVariable < last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var x = xs[i];
      if (stop) {
        if (x.length === 1) {
          return x;
        }
      }
    }
     while ((!stop || !(x == null)) && inductionVariable < last);
  return null;
}
function totalLengthOfNonNull(xs, stop) {
  var i = 0;
  var n = 0;
  while (i < xs.length && (!(xs[i] == null) || !stop)) {
    n = n + ensureNotNull(xs[i]).length | 0;
    i = i + 1 | 0;
  }
  return n;
}

