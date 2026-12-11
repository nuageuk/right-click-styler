# Released data fixtures

Every file here was written by released code, never by the code under test.

- `released-profile-main.properties`, `released-profile-alt.properties`, `released-exports.txt`,
  `released-pixels.txt`: the v1.0.x theme format, with a single opacity value.
- `released-profile-v1.2.0.properties`, `released-exports-v1.2.0.txt`, `released-pixels-v1.2.0.txt`:
  written by the compiled `v1.2.0` tag. `Theme` and `ThemeManager` are identical in v1.1.0, v1.1.1,
  v1.1.2 and v1.2.0, so these cover the format with separate background and hover opacity.

The values are synthetic; none come from a real RuneLite profile.
