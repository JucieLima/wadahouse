---
name: Kimura Wada Operational Canvas
colors:
  surface: '#fcf9f8'
  surface-dim: '#dcd9d9'
  surface-bright: '#fcf9f8'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#f6f3f2'
  surface-container: '#f0edec'
  surface-container-high: '#ebe7e7'
  surface-container-highest: '#e5e2e1'
  on-surface: '#1c1b1b'
  on-surface-variant: '#5f3e3b'
  inverse-surface: '#313030'
  inverse-on-surface: '#f3f0ef'
  outline: '#946e69'
  outline-variant: '#e9bcb6'
  surface-tint: '#c00010'
  primary: '#bb000f'
  on-primary: '#ffffff'
  primary-container: '#ea0017'
  on-primary-container: '#fffbff'
  inverse-primary: '#ffb4ab'
  secondary: '#b6161b'
  on-secondary: '#ffffff'
  secondary-container: '#da3430'
  on-secondary-container: '#fffbff'
  tertiary: '#bb0022'
  on-tertiary: '#ffffff'
  tertiary-container: '#e9002d'
  on-tertiary-container: '#fffbff'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#ffdad5'
  primary-fixed-dim: '#ffb4ab'
  on-primary-fixed: '#410002'
  on-primary-fixed-variant: '#930009'
  secondary-fixed: '#ffdad6'
  secondary-fixed-dim: '#ffb4ab'
  on-secondary-fixed: '#410002'
  on-secondary-fixed-variant: '#93000d'
  tertiary-fixed: '#ffdad7'
  tertiary-fixed-dim: '#ffb3af'
  on-tertiary-fixed: '#410005'
  on-tertiary-fixed-variant: '#930018'
  background: '#fcf9f8'
  on-background: '#1c1b1b'
  surface-variant: '#e5e2e1'
typography:
  headline-xl:
    fontFamily: Inter
    fontSize: 2.5rem
    fontWeight: '800'
    lineHeight: 3rem
    letterSpacing: -0.03em
  headline-lg:
    fontFamily: Inter
    fontSize: 2rem
    fontWeight: '700'
    lineHeight: 2.5rem
    letterSpacing: -0.02em
  headline-md:
    fontFamily: Inter
    fontSize: 1.5rem
    fontWeight: '700'
    lineHeight: 2rem
    letterSpacing: -0.015em
  headline-sm:
    fontFamily: Inter
    fontSize: 1.25rem
    fontWeight: '600'
    lineHeight: 1.75rem
    letterSpacing: -0.01em
  title-md:
    fontFamily: Inter
    fontSize: 1.125rem
    fontWeight: '600'
    lineHeight: 1.5rem
    letterSpacing: -0.005em
  title-sm:
    fontFamily: Inter
    fontSize: 1rem
    fontWeight: '600'
    lineHeight: 1.375rem
  body-lg:
    fontFamily: Inter
    fontSize: 1rem
    fontWeight: '400'
    lineHeight: 1.5rem
  body-md:
    fontFamily: Inter
    fontSize: 0.875rem
    fontWeight: '400'
    lineHeight: 1.25rem
  body-sm:
    fontFamily: Inter
    fontSize: 0.75rem
    fontWeight: '400'
    lineHeight: 1rem
  label-lg:
    fontFamily: Inter
    fontSize: 0.875rem
    fontWeight: '600'
    lineHeight: 1.25rem
    letterSpacing: 0.01em
  label-md:
    fontFamily: Inter
    fontSize: 0.75rem
    fontWeight: '600'
    lineHeight: 1rem
    letterSpacing: 0.02em
  label-sm:
    fontFamily: Inter
    fontSize: 0.6875rem
    fontWeight: '700'
    lineHeight: 0.875rem
    letterSpacing: 0.04em
  headline-lg-mobile:
    fontFamily: Inter
    fontSize: 1.625rem
    fontWeight: '700'
    lineHeight: 2rem
    letterSpacing: -0.02em
rounded:
  sm: 0.125rem
  DEFAULT: 0.25rem
  md: 0.375rem
  lg: 0.5rem
  xl: 0.75rem
  full: 9999px
spacing:
  gutter: 1.5rem
  margin: 2rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2.5rem
---

## Brand & Style

This design system translates the discipline, precision, and heritage of Brazilian Jiu-Jitsu into an operational desktop operating system. It communicates martial authority, uncompromising efficiency, and focused athleticism. Designed for academy directors, head coaches, and front-desk coordinators, the interface avoids decorative clutter in favor of an ergonomic, high-density environment that thrives in high-tempo operational settings.

The aesthetic fuses **Corporate / Modern SaaS architecture** with **disciplined minimalist contrast**. High-contrast grounding through obsidian surfaces (`#0D0D0D`) evokes black-belt precision and traditional mat aesthetics, while laser-focused crimson accents (`#F20519`) channel the intensity, lineage, and physical drive of the Kimura tradition. Clean, crisp white cards sit elevated over a neutral stage, offering immediate legibility, high scanning speeds, and uncompromised structural clarity.

## Colors

The palette directly honors the Kimura Wada martial lineage, replacing previous teal tones with an aggressive, purposeful red scale anchored against deep carbon neutrals and pure functional surfaces.

### Semantic Mapping & Architecture
- **Primary (`#F20519`)**: The primary operational accent. Reserved strictly for forward action buttons, key metrics, active tab markers, primary focus indicators, and confirmation states.
- **Secondary (`#A60311`)**: Deep carmine/bordeaux. Used for hover states on primary elements, badge backgrounds, premium membership flags, deep headers, and high-impact structural accents.
- **Tertiary (`#F20530`)**: Vibrant crimson highlight. Used for subtle gradients, notification pings, high-urgency warnings, and active live-mat indicators.
- **Neutral Core (`#0D0D0D`)**: Deep obsidian black. Forms the high-contrast foundation for permanent desktop navigation sidebars, mastheads, modal backdrops, and top-tier typography.
- **Canvas Base (`#F2F2F2`)**: Off-white architectural backdrop. Provides a low-strain, glare-free foundation across wide desktop monitors.
- **Surface Elevation (`#FFFFFF`)**: Pure card and table surfaces, cleanly delineated with subtle borders (`#E5E5E5`) to maintain optical separation.
- **Text Tiers**:
  - `text-primary`: `#0D0D0D`
  - `text-secondary`: `#555555`
  - `text-muted`: `#888888`
  - `text-inverse`: `#FFFFFF`

## Typography

The typography utilizes **Inter** throughout all hierarchies, leveraging its neutral geometry, dense metric legibility, and tabular numeral support ideal for academy rosters, belt gradings, and financial metrics.

- **Weight Hierarchy**: Bold (700) and Extra Bold (800) are reserved for system metrics and tier headers to convey martial conviction. Medium (500) and Regular (400) maintain neutral clarity in data-heavy grids.
- **Numbers and Data**: All tabular listings, check-in counts, and class capacities must explicitly activate OpenType tabular figures (`tnum`) and slashed zeros to ensure vertical alignment across data columns.
- **Uppercase Labels**: Category badges, belt rank indicators, and tracking tags leverage `label-sm` with full uppercase styling and relaxed tracking (+0.04em).

## Layout & Spacing

The layout model is tailored for large-screen desktop management consoles (1440px+ baseline), maintaining structured density:

- **Desktop Framework**:
  - **Fixed Sidebar Navigation**: Width fixed at `260px` (or `72px` collapsed) anchored in `#0D0D0D`.
  - **Workspace Canvas**: Fluid container with minimum canvas padding of `margin` (`2rem`) around the main view.
  - **Grid Architecture**: 12-column dynamic layout using `1.5rem` gutters. Cards snap predictably across 3, 4, 6, or 12-column segments.
- **Density Standards**:
  - Data grids and student lists adopt compact 44px row heights for rapid mouse-driven workflows.
  - Form groups and student profile headers adopt comfortable spacing (`space-lg`) to avoid visual exhaustion.
- **Responsive Adaptations**:
  - **Tablet (768px - 1024px)**: Sidebar shifts to collapsible rail (`72px`), margin reduces to `1.25rem`, gutters drop to `1rem`.
  - **Mobile (< 768px)**: Navigation moves to bottom bar/drawer, columns stack to a single span, canvas margin resets to `1rem`.

## Elevation & Depth

Visual hierarchy uses a refined combination of **low-contrast outlines** and **subtle ambient shadows**, avoiding heavy skeuomorphism:

- **Base Canvas**: Flat `#F2F2F2` background.
- **Level 1 (Surface Cards & Table Containers)**: Pure `#FFFFFF` surface bordered by a crisp `1px solid #E5E5E5` hairline border. Elevation is augmented by an ambient shadow: `0 1px 3px rgba(13, 13, 13, 0.04), 0 4px 12px rgba(13, 13, 13, 0.02)`.
- **Level 2 (Popovers, Flyout Drawers, Dropdowns)**: Elevated `#FFFFFF` surface with `1px solid #D4D4D4` edge definition and shadow: `0 8px 24px -4px rgba(13, 13, 13, 0.10), 0 2px 6px -1px rgba(13, 13, 13, 0.06)`.
- **Level 3 (Modal Dialogs & Confirmation Overlays)**: Backed by a full canvas scrim (`rgba(13, 13, 13, 0.75)` with `backdrop-filter: blur(4px)`). Modals sit at `0 20px 40px -8px rgba(0, 0, 0, 0.28)`.
- **Active Selection Depth**: Selected items receive an intense left accent marker (`3px solid #F20519`) rather than elevation changes, preserving precise spatial alignment in tables and lists.

## Shapes

The design system enforces a **Soft (`1`)** shape language, prioritizing functional sharpness, discipline, and architectural stability over playful softness:

- **Base Elements (Buttons, Inputs, Badges)**: `0.25rem` (4px) border radius. Gives touchpoints structure without sharp brutalist edges.
- **Surface Containers (Cards, Tables, Panels)**: `rounded-lg` at `0.5rem` (8px) for balanced framing on high-resolution displays.
- **Overlays (Modals, Large Drawers)**: `rounded-xl` at `0.75rem` (12px) for refined containment.
- **Status Dots & Avatars**: Strictly circular (`9999px`) to create clear geometric contrast against rectangular operational layouts.

## Components

### Buttons
- **Primary**: Solid background `#F20519`, label in `#FFFFFF`, font weight 600, radius 4px. Hover transitions to `#A60311`. Active click state scales subtly to `0.98`. Focus ring uses an offset 2px `#F20519` border.
- **Secondary (Dark/Structural)**: Solid background `#0D0D0D`, label in `#FFFFFF`. Hover transitions to `#262626`.
- **Outline / Ghost**: Background transparent, border `1px solid #D4D4D4`, label `#0D0D0D`. Hover applies `#F2F2F2` background with `#0D0D0D` border.
- **Destructive**: Border `1px solid #F20519`, text `#F20519`. Hover fills background with `#F20519` and text `#FFFFFF`.

### Chips & Badges
- **Belt Rank Tags**: Rectangular tags with 4px radius.
  - Black Belt: `#0D0D0D` fill with `#F20519` stripe accent and white text.
  - Standard Status Chips (Active, Checked In, Trial): Solid light tint background (`rgba(242, 5, 25, 0.08)`), text `#A60311`, border `1px solid rgba(242, 5, 25, 0.2)`.
- **Neutral Metadata Chips**: `#EBEBEB` fill, `#333333` text, no border.

### Inputs & Form Controls
- **Text Inputs**: Height 40px, background `#FFFFFF`, border `1px solid #D4D4D4`, radius 4px, text `#0D0D0D`, typography `body-md`. Focus transitions border to `#F20519` with a subtle ring: `0 0 0 3px rgba(242, 5, 25, 0.15)`.
- **Search Fields**: Integrated left magnifying icon (`#888888`), inline keyboard shortcut indicator badge (`Ctrl+K` or `⌘K`) aligned right.
- **Checkboxes & Radios**: Custom 16x16px frame, border `1.5px solid #888888`, radius 3px (checkbox) or circular (radio). Checked state fills `#F20519` with white checkmark glyph.

### Lists & Data Tables
- **Header Row**: Height 40px, uppercase `label-sm` text, color `#555555`, border bottom `1px solid #E5E5E5`, background `#FAFAFA`.
- **Data Rows**: Height 48px, background `#FFFFFF`, border bottom `1px solid #F0F0F0`, hover background `#F9F9F9`.
- **Selection State**: Background `rgba(242, 5, 25, 0.03)` with left edge highlight `3px solid #F20519`.

### Cards & Metrics
- **Metric Stat Cards**: White background, 8px radius, 1px solid border `#E5E5E5`, padding `space-md` (`1rem`). Contains muted uppercase label (`label-sm`), massive value display (`headline-md`), and trend indicator pill (green for retention growth, `#F20519` for churn risk).
- **Attendance / Mat Grid**: Live tatame occupancy layout mapping student avatar dots against assigned mat areas with status rings (`#F20519` for sparring, `#555555` for drilling).