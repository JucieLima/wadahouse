---
name: WadaHouse Core Desktop
colors:
  surface: '#f7f9fd'
  surface-dim: '#d8dade'
  surface-bright: '#f7f9fd'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#f2f4f8'
  surface-container: '#eceef2'
  surface-container-high: '#e6e8ec'
  surface-container-highest: '#e0e3e6'
  on-surface: '#191c1f'
  on-surface-variant: '#3e4948'
  inverse-surface: '#2d3134'
  inverse-on-surface: '#eff1f5'
  outline: '#6e7978'
  outline-variant: '#bdc9c7'
  surface-tint: '#006a65'
  primary: '#006762'
  on-primary: '#ffffff'
  primary-container: '#1e827c'
  on-primary-container: '#f3fffd'
  inverse-primary: '#7dd6ce'
  secondary: '#515f78'
  on-secondary: '#ffffff'
  secondary-container: '#d2e0fe'
  on-secondary-container: '#55637c'
  tertiary: '#006947'
  on-tertiary: '#ffffff'
  tertiary-container: '#00855b'
  on-tertiary-container: '#f5fff6'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#99f2ea'
  primary-fixed-dim: '#7dd6ce'
  on-primary-fixed: '#00201e'
  on-primary-fixed-variant: '#00504c'
  secondary-fixed: '#d6e3ff'
  secondary-fixed-dim: '#b9c7e4'
  on-secondary-fixed: '#0d1c31'
  on-secondary-fixed-variant: '#3a475f'
  tertiary-fixed: '#6ffbbe'
  tertiary-fixed-dim: '#4edea3'
  on-tertiary-fixed: '#002113'
  on-tertiary-fixed-variant: '#005236'
  background: '#f7f9fd'
  on-background: '#191c1f'
  surface-variant: '#e0e3e6'
typography:
  display-lg:
    fontFamily: Inter
    fontSize: 32px
    fontWeight: '700'
    lineHeight: 40px
  display-sm:
    fontFamily: Inter
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
  headline-lg:
    fontFamily: Inter
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 28px
  headline-md:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 24px
  headline-sm:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '600'
    lineHeight: 20px
  body-lg:
    fontFamily: Inter
    fontSize: 15px
    fontWeight: '400'
    lineHeight: 22px
  body-md:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '400'
    lineHeight: 18px
  body-sm:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 16px
  label-lg:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '600'
    lineHeight: 18px
  label-md:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '600'
    lineHeight: 14px
    letterSpacing: 0.04em
  data-mono:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '500'
    lineHeight: 18px
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 1rem
  gutter-dense: 0.5rem
  margin: 1.5rem
  margin-panel: 1.25rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 0.75rem
  space-lg: 1rem
  space-xl: 1.5rem
---

## Brand & Style

This design system delivers a purposeful, enterprise-grade desktop management environment engineered specifically for martial arts operations, student belt lineage tracking, and academy business workflows.

The visual style blends **Corporate Modern** clarity with the disciplined structure of traditional athletic environments:
- **Atmosphere:** Controlled, focused, and institutional. It balances deep navy authority with refined teal action points, avoiding recreational or neon gym tropes in favor of executive operational software.
- **Form Factor Principle:** True desktop-native desktop software architecture (JavaFX / desktop client UX). Dense, keyboard-navigable data entry, persistent visibility, explicit visual affordances, and zero mobile-first drawer or bottom-sheet conventions.
- **Audience:** Academy owners, head instructors, front-desk administrators, and billing coordinators demanding high legibility under varying front-desk lighting conditions and rapid keyboard-driven input throughput.

## Colors

The palette establishes an immediate structural separation between navigation/system states and active data entry workspaces:

- **Structural Canvas:** The base application window is `#F4F6FA`. Work surfaces, modal panels, and form groupings sit on crisp white (`#FFFFFF`) to establish sharp visual contrast against the muted canvas.
- **Structural Nav / Hierarchy:** Deep Dark Navy (`#142238`) defines persistent structural frames (sidebar, title header strips), accented by Secondary Navy (`#1D2E49`) for container tiers, active rail items, and sub-navigation segments.
- **Primary Operational Accent:** Deep Teal (`#23857F`) handles primary confirmation, positive workflows, attendance checkpoints, and check-ins. Interactive states resolve to `#1E706B` (hover) and `#175753` (active/pressed), backed by `#E8F4F3` for light teal badges and selection fills.
- **Text & Content Hierarchy:** Charcoal `#17243B` provides high-contrast optical clarity for operational records; secondary metadata uses `#64748B`; muted field descriptors, column headers, and structural hints use `#475569`.
- **System Diagnostics & Status Feedback:**
  - *Success:* `#10B981` (Surface: `#ECFDF5`, Border: `#A7F3D0`) for active memberships, paid tuition, rank promotions.
  - *Error / Alert:* `#EF4444` (Surface: `#FEF2F2`, Border: `#FCA5A5`) for delinquent accounts, safety waivers missing, attendance blocks.
  - *Warning:* `#F59E0B` (Surface: `#FFFBEB`, Border: `#FDE68A`) for expiring rank trials, pending physical clearances, inventory thresholds.

## Typography

The type system prioritizes high-speed scan efficiency and compact density suited for wide aspect-ratio desktop screens (1366x768 / 1440x900 and above).

- **Typeface Selection:** Inter is applied across all roles to ensure geometric stability, clean tabular alignment, and crisp rasterization across both high-DPI and legacy desktop displays.
- **Hierarchy & Case:**
  - Form input labels and panel headings use `label-md` and `headline-sm` with strong mid-weight contrast (`500` and `600`) to guarantee legibility when reviewing wide multi-column membership tables.
  - Category metadata and table column indicators adopt uppercase `label-sm` with explicit letter-spacing (`0.04em`) to cleanly separate metadata headers from record row content.
- **Numerical Data Alignment:** For belt promotion days, check-in logs, and tuition currencies, tabular numerical metrics rely on proportional tabular figures (`tnum` font feature) to maintain vertical columnar stability.

## Layout & Spacing

The layout adheres to a fixed-shell, fluid-workspace desktop paradigm optimized for target monitor resolutions of 1366x768, 1440x900, and 1920x1080:

- **Master Desktop Shell:**
  - **Left Rail (Fixed 240px):** Non-collapsing Deep Dark Navy (`#142238`) sidebar hosting branding, belt hierarchy nav, academy roster links, and system utility controls.
  - **Top Application Bar (Fixed 56px):** Persistent bar containing context breadcrumbs, quick global search (`Ctrl+K`), quick check-in modal launcher, and operator identity.
  - **Content Workspace:** Fluid canvas (`#F4F6FA`) with fixed `1.5rem` outer margins (`margin`) and internal standard `1rem` gutters (`gutter`).
- **Data Densities:**
  - Forms, attendance rosters, and student record cards utilize an 8px base rhythm with half-step 4px micro alignments (`space-xs` = 4px, `space-sm` = 8px, `space-md` = 12px, `space-lg` = 16px, `space-xl` = 24px).
  - Multi-pane views (e.g., student roster list on left, detailed belt timeline and billing profile on right) employ a dual-panel arrangement with a split ratio of 380px fixed list and remaining fluid profile canvas.

## Elevation & Depth

Visual hierarchy uses crisp boundaries and restrained, ambient desktop shadows rather than exaggerated web blurs:

- **Flat Architectural Baseline:** Flat structural containers avoid floating illusions. Cards and data panes sit directly on `#F4F6FA` bounded by `#E2E8F0` hairline borders (1px solid).
- **Surface Elevation (Cards & Record Panels):**
  - Ambient shadow: `0 1px 3px rgba(20, 34, 56, 0.05), 0 1px 2px rgba(20, 34, 56, 0.03)` with standard `border: 1px solid #E2E8F0`.
- **Flyout Elevation (Dropdown Menus, Date Pickers, Autocomplete):**
  - Elevated shadow: `0 4px 12px rgba(20, 34, 56, 0.10), 0 1px 3px rgba(20, 34, 56, 0.06)`, framed by `#CBD5E1` boundary stroke.
- **Modal System Windows (Promotion Confirmation, Waiver Viewers):**
  - High elevation: `0 12px 28px rgba(20, 34, 56, 0.18), 0 2px 6px rgba(20, 34, 56, 0.08)`, centered with a 30% alpha navy backdrop scrim (`rgba(20, 34, 56, 0.45)`).

## Shapes

The design system establishes a uniform **6px base corner radius** (`0.375rem`, roundedness tier 2 variant) tailored to structured enterprise desktop software:

- **Form Controls & Inputs:** 6px radius. Maintains sharp, geometric alignment across vertical stacks of text fields, combos, and spin boxes.
- **Panels & Surface Containers:** 8px radius (`rounded-lg`) for major white content modules and dialog cards.
- **Status Tags & Belt Indicators:** 4px radius (`rounded-sm`) for compact density badges. Status chips avoid pill shapes (`9999px`) to maintain the rigorous architectural feel of an operational cockpit.

## Components

### Form Inputs & Text Fields
- **Geometry:** Height strictly normalized to `38px` (compact) or `40px` (standard data entry). 6px border radius.
- **Base State:** Background `#FFFFFF`, border `1px solid #CBD5E1`, typography `13px Inter` `#17243B`. Internal padding `0 12px`.
- **Labels:** Persistent, non-floating labels above the field in `12px Inter medium` (`#475569`) with `4px` bottom gap.
- **Focus State:** Border changes to Teal `#23857F` with a crisp outer glow/focus ring: `box-shadow: 0 0 0 3px rgba(35, 133, 127, 0.18)`.
- **Disabled & Read-Only State:** Background `#F8FAFC`, border `1px solid #E2E8F0`, text `#94A3B8`. Integrated right-aligned lock glyph (`14px`) in `#94A3B8` indicating automated or restricted fields (e.g., Member ID, Belt Promotion Date, Automated Ledger UID).

### Buttons
- **Primary Action (Check-in, Save, Promote):** Background `#23857F`, text `#FFFFFF`, height `38px`, padding `0 16px`, 6px radius, `font-weight: 600`. Hover: `#1E706B`. Active/Pressed: `#175753`. Focus ring: `0 0 0 3px rgba(35, 133, 127, 0.3)`.
- **Secondary Action (Cancel, Export, Print):** Background `#FFFFFF`, border `1px solid #CBD5E1`, text `#17243B`. Hover: background `#F8FAFC`, border `#94A3B8`.
- **Destructive Action (Revoke Belt, Terminate Contract):** Background `#FEF2F2`, border `1px solid #FCA5A5`, text `#EF4444`. Hover: background `#EF4444`, text `#FFFFFF`.
- **Toolbar / Icon Buttons:** Square `36x36px`, borderless or subtle stroke, text `#64748B`, hover background `#E2E8F0`.

### Desktop Navigation Sidebar
- **Shell Styling:** Persistent `240px` width, background `#142238`, right border `1px solid #0F172A`.
- **Nav Items:** Height `40px`, horizontal padding `12px`, corner radius `6px`, text `#94A3B8`. Left-aligned 18px icons.
- **Active Selection:** Background `#1D2E49`, typography `#FFFFFF` (`font-weight: 600`), accented with a `3px` solid `#23857F` vertical bar on the absolute left edge.
- **Sub-Nav Sections:** Section dividers labeled in uppercase `11px` `#64748B` with `8px` top/bottom margins.

### Cards & Grouping Panels
- **Structure:** Background `#FFFFFF`, border `1px solid #E2E8F0`, corner radius `8px`, ambient shadow.
- **Panel Header:** Integrated header banner or bottom-bordered strip (`border-bottom: 1px solid #F1F5F9`) with `14px` bold title (`#17243B`) and optional right-aligned micro-actions (Filter, Add, Refresh).
- **Interior Padding:** `16px` or `20px` uniform padding.

### Data Tables (Roster & Attendance Grid)
- **Table Header:** Height `34px`, background `#F8FAFC`, border-bottom `1px solid #E2E8F0`. Labels in `11px` uppercase `#475569` font weight `600`.
- **Rows:** Height `40px` standard, border-bottom `1px solid #F1F5F9`. Hover state: `#F8FAFC`. Selected row: `#E8F4F3` with `#23857F` text highlights.
- **Cells:** Vertical centering, 12px horizontal padding, monospaced tabular numerical figures for dates and monetary counts.

### Checkboxes & Radio Controls
- **Geometry:** 16x16px square (checkbox) or circle (radio), 4px radius for checkbox.
- **Border:** `1.5px solid #94A3B8`, background `#FFFFFF`.
- **Checked State:** Background `#23857F`, border `#23857F`, crisp white center mark. Focus ring identical to text inputs.

### Status Chips & Rank Badges
- **Status Badge:** Height `22px`, padding `0 8px`, 4px radius, `font-size: 11px`, `font-weight: 600`.
- **Variants:**
  - *Active / Paid:* `#ECFDF5` background, `#10B981` text, `#A7F3D0` 1px border.
  - *Suspended / Overdue:* `#FEF2F2` background, `#EF4444` text, `#FCA5A5` 1px border.
  - *Trial / Pending:* `#FFFBEB` background, `#F59E0B` text, `#FDE68A` 1px border.
- **Martial Arts Rank Badges (BJJ Specific):** Standardized horizontal strip (`18px` height, `48px` width) displaying belt base color with right-edge black rank bar containing white stripe tick marks.