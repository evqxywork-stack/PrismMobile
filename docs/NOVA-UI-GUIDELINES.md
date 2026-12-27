# Nova workspace design checklist

Nova is an independent mobile-first workspace, not a desktop-window skin. Keep a single context-aware navigation rail, with a compact navigation menu when width is limited. Avoid duplicated titles, persistent empty inspectors, and filler cards. Use real project artwork and a distinct visual hierarchy.

- Use the 4/8dp spacing grid. Keep type in sp; text may wrap instead of clipping. Reserve accent for the decisive action or a homogeneous collection of actions; related options should remain quieter.
- Keep the library and catalog content-led. Selecting a project can reveal supplementary details, but no large default placeholder panel. Direct actions must operate on the exact selected instance or result and keep busy/error feedback.
- Use explicit switches for binary settings, compact values for options, and entries for specialized editors. On wide screens balance related settings into columns; stack them on small screens.
- In Skin Studio the real pixel canvas and 3D preview are the central interactive elements, not decorations. Dock palettes and tools when space permits, and use compact scrollable strips otherwise. Preserve draft safety, undo/redo and export.
- Test narrow portrait, short landscape, wide landscape, Russian labels and actual taps instead of judging a static mockup alone. Prefer 48dp touch targets where feasible, readable color contrast (4.5:1 for normal text), and restrained animation respecting system preferences.

Reference guides: [Android grids](https://developer.android.com/design/ui/mobile/guides/layout-and-content/grids-and-units), [adaptive Views](https://developer.android.com/develop/ui/views/layout/responsive-adaptive-design-with-views), [Android accessibility](https://developer.android.com/guide/topics/ui/accessibility/apps), [GNOME HIG](https://developer.gnome.org/hig/principles), [GNOME navigation](https://developer.gnome.org/hig/guidelines/navigation.html), [GitHub Primer buttons](https://primer.style/product/components/button/guidelines/), [Krita workspace](https://docs.krita.org/en/user_manual/getting_started/navigation.html).

No demonstration screenshots are published in this repository.
