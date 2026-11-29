const configuredMaxLength = Number(import.meta.env.VITE_USERNAME_MAX_LENGTH || 64);
export const USERNAME_MAX_LENGTH = Number.isInteger(configuredMaxLength)
  ? Math.min(64, Math.max(1, configuredMaxLength))
  : 64;
const USERNAME_PATTERN = /^[A-Za-z0-9_]+$/;

export function validateUsername(value) {
  if (!value) return 'Enter a username to check.';
  if (value.length > USERNAME_MAX_LENGTH) return `Use ${USERNAME_MAX_LENGTH} characters or fewer.`;
  if (!USERNAME_PATTERN.test(value)) return 'Use letters, numbers, and underscores only.';
  return '';
}
