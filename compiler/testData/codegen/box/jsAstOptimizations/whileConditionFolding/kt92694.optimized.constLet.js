function firstShortFor(xs) {
  let inductionVariable = 0;
  const last = xs.length;
  if (inductionVariable < last) {
    let x;
    do {
      const i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      x = xs[i];
      if (x.length === 1) {
        return x;
      }
    }
     while (!(x == null) && inductionVariable < last);
  }
  return null;
}
function firstShortDoWhile(xs) {
  let i = 0;
  let x;
  do {
    const _unary__edvuaz = i;
    i = _unary__edvuaz + 1 | 0;
    x = xs[_unary__edvuaz];
    if (x.length === 1) {
      return x;
    }
  }
   while (!(x == null) && i < xs.length);
  return null;
}
function firstShortForWithNestedIf(xs, stop) {
  let inductionVariable = 0;
  const last = xs.length;
  if (inductionVariable < last) {
    let x;
    do {
      const i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      x = xs[i];
      if (stop) {
        if (x.length === 1) {
          return x;
        }
      }
    }
     while ((!stop || !(x == null)) && inductionVariable < last);
  }
  return null;
}
function totalLengthOfNonNull(xs, stop) {
  let i = 0;
  let n = 0;
  while (i < xs.length && (!(xs[i] == null) || !stop)) {
    n = n + ensureNotNull(xs[i]).length | 0;
    i = i + 1 | 0;
  }
  return n;
}

