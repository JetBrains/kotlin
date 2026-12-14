function box() {
  let i = 0;
  let j = 0;
  let k = 0;
  let result = '';
  $l$loop_0: while (i < 3) {
    let tmp;
    if (j > 2) {
      break $l$loop_0;
    } else {
      tmp = j - 1 | 0;
    }
    const a = tmp;
    if (k > 2)
      break $l$loop_0;
    i = i + 1 | 0;
    j = j + 1 | 0;
    k = k + 1 | 0;
    result = result + ('a=' + a + ';');
  }
  if (!(result === 'a=-1;a=0;a=1;'))
    return 'fail: ' + result;
  return 'OK';
}
