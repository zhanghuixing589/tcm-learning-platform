import { describe, it, expect } from "vitest";
import { safeRedirect, canEnter, authTarget } from "./access";

describe("route access", () => {
  it("allows only local redirects outside login and register", () => {
    expect(safeRedirect("https://evil.example")).toBe("/account");
    expect(safeRedirect("//evil.example")).toBe("/account");
    expect(safeRedirect("/login")).toBe("/account");
    expect(safeRedirect("/account")).toBe("/account");
  });
  it("requires authentication and the matching management permission", () => {
    expect(canEnter({ requiresAuth: true }, null)).toBe(false);
    expect(
      canEnter({ permission: "system:user:manage" }, { permissions: [] }),
    ).toBe(false);
    expect(
      canEnter(
        { permission: "system:user:manage" },
        { permissions: ["system:user:manage"] },
      ),
    ).toBe(true);
  });
  it("does not interpret dormant target permissions as access to legacy review routes", () => {
    expect(canEnter({ anyPermissions: ["knowledge:review", "community:moderate"] }, {
      permissions: ["source:review", "science:professional:review", "science:review", "community:case:manage"],
    })).toBe(false);
  });
  it("admits an existing reviewer or moderator without requiring administrator permissions", () => {
    const review = {
      requiresAuth: true,
      anyPermissions: ["knowledge:review", "community:moderate"],
    };
    expect(canEnter(review, null)).toBe(false);
    expect(canEnter(review, { permissions: [] })).toBe(false);
    expect(canEnter(review, { permissions: ["knowledge:review"] })).toBe(true);
    expect(canEnter(review, { permissions: ["community:moderate"] })).toBe(
      true,
    );
    expect(canEnter(review, { permissions: ["system:user:manage"] })).toBe(
      false,
    );
    expect(
      canEnter(
        { ...review, permission: "system:job:manage" },
        { permissions: ["knowledge:review"] },
      ),
    ).toBe(false);
    expect(canEnter({ anyPermissions: [] }, { permissions: [] })).toBe(false);
  });
});

it("keeps the original internal query and hash through registration", () => {
  const target = "/science/resources/42?revisionId=9&read=1#chapter";
  const signup = authTarget("/register", target);
  expect(authTarget("/login", signup.query.redirect, true)).toEqual({
    path: "/login", query: { redirect: target, registered: "1" },
  });
  for (const unsafe of ["//example.com", "/register", "/login?x", ["/qa"]])
    expect(authTarget("/register", unsafe).query.redirect).toBe("/account");
});
