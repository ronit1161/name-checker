const USERNAME_PATTERN = /^[A-Za-z0-9]+$/;

export function getUsernameValidationError(username) {
  if (username.length === 0) {
    return '';
  }
  if (username.length < 4 || username.length > 16) {
    return 'Use between 4 and 16 characters.';
  }
  if (!USERNAME_PATTERN.test(username)) {
    return 'Use English letters and numbers only. Spaces and symbols are not allowed.';
  }
  return '';
}
