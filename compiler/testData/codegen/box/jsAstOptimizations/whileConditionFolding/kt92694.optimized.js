function firstShortFor(xs) {
  var inductionVariable = 0;
  var last = xs.length;
  if (inductionVariable < last)
    $l$loop: do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var x = xs[i];
      if (x == null) {
        break $l$loop;
      } else if (x.length === 1) {
        return x;
      }
    }
     while (inductionVariable < last);
  return null;
}
function firstShortDoWhile(xs) {
  var i = 0;
  $l$loop: do {
    var _unary__edvuaz = i;
    i = _unary__edvuaz + 1 | 0;
    var x = xs[_unary__edvuaz];
    if (x == null) {
      break $l$loop;
    } else if (x.length === 1) {
      return x;
    }
  }
   while (i < xs.length);
  return null;
}
function firstShortForWithNestedIf(xs, stop) {
  var inductionVariable = 0;
  var last = xs.length;
  if (inductionVariable < last)
    $l$loop: do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var x = xs[i];
      if (stop) {
        if (x == null) {
          break $l$loop;
        } else if (x.length === 1) {
          return x;
        }
      }
    }
     while (inductionVariable < last);
  return null;
}
function totalLengthOfNonNull(xs, stop) {
  var i = 0;
  var n = 0;
  $l$loop: while (i < xs.length) {
    if (xs[i] == null) {
      if (stop)
        break $l$loop;
    } else {
      n = n + ensureNotNull(xs[i]).length | 0;
    }
    i = i + 1 | 0;
  }
  return n;
}

