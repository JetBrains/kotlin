function swap(a, i, j) {
  var temp = a[i];
  a[i] = a[j];
  a[j] = temp;
}
function box() {
  // Inline function 'kotlin.intArrayOf' call
  var a = new Int32Array([2, 4, 8, 16]);
  swap(a, 1, 3);
  if (!(a[1] === 16) || !(a[3] === 4))
    return 'fail';
  return 'OK';
}

