/*
 * Strict key=value runtime profile loader for VivoRoot 99491.
 * Unknown keys, missing keys, trailing garbage or out-of-range values fail closed.
 */
#include "wacom.h"
#include <ctype.h>
#include <stddef.h>

struct field_def {
    const char *key;
    size_t off;
    int is_str;
    int max_val_u32; /* 1 if value must fit u32 */
};

#define OFF(m) offsetof(struct wprof, m)
#define F_U64(k, m) { (k), OFF(m), 0, 0 }
#define F_U32(k, m) { (k), OFF(m), 0, 1 }
#define F_STR(k, m) { (k), OFF(m), 1, 0 }

static const struct field_def FIELDS[] = {
    F_STR("release", release),
    F_STR("tag", tag),
    F_U64("sym_inject_event", sym_inject_event),
    F_U64("sym_selinux_state", sym_selinux_state),
    F_U64("sym_sysctl_bootid", sym_sysctl_bootid),
    F_U64("sym_tp_sys_exit", sym_tp_sys_exit),
    F_U64("sym_kptr_restrict", sym_kptr_restrict),
    F_U64("sym_module_notify_list", sym_module_notify_list),
    F_U64("sym_load_module", sym_load_module),
    F_U64("sym_kprobe_table", sym_kprobe_table),
    F_U64("sym_aggr_pre_handler", sym_aggr_pre_handler),
    F_U64("sym_pre_handler_kretprobe", sym_pre_handler_kretprobe),
    F_U64("sym_modules", sym_modules),
    F_U64("timer_site_static", timer_site_static),
    F_U64("timer_site_low21", timer_site_low21),
    F_U64("cred_site_low21", cred_site_low21),
    F_U64("task_site_low21", task_site_low21),
    F_U32("timer_burst", timer_burst),
    F_U32("timer_alloc", timer_alloc),
    F_U32("task_alloc_bytes", task_alloc_bytes),
    F_U32("task_alloc_max", task_alloc_max),
    F_U32("uhid_dev_req", uhid_dev_req),
    F_U32("uhid_dev_alloc", uhid_dev_alloc),
    F_U32("dev_alloc_req", dev_alloc_req),
    F_U32("dev_alloc_size", dev_alloc_size),
    F_U32("cred_size", cred_size),
    F_U32("idev_evbit", idev_evbit),
    F_U32("idev_swbit", idev_swbit),
    F_U32("idev_sw", idev_sw),
    F_U32("idev_event", idev_event),
    F_U32("idev_grab", idev_grab),
    F_U32("idev_event_lock", idev_event_lock),
    F_U32("idev_num_vals", idev_num_vals),
    F_U32("idev_max_vals", idev_max_vals),
    F_U32("idev_vals", idev_vals),
    F_U32("idev_hlist", idev_hlist),
    F_U32("idev_inhibited", idev_inhibited),
    F_U32("ih_open", ih_open),
    F_U32("ih_dev", ih_dev),
    F_U32("ih_handler", ih_handler),
    F_U32("ihandler_event", ihandler_event),
    F_U32("ihandler_events", ihandler_events),
    F_U32("uhid_input_data", uhid_input_data),
    F_U32("cred_uid", cred_uid),
    F_U32("cred_euid", cred_euid),
    F_U32("cred_fsuid", cred_fsuid),
    F_U32("cred_securebits", cred_securebits),
    F_U32("cred_cap_effective", cred_cap_effective),
    F_U32("cred_cap_bset", cred_cap_bset),
    F_U32("ts_real_cred", ts_real_cred),
    F_U32("ts_cred", ts_cred),
    F_U32("ts_comm", ts_comm),
    F_U32("tp_funcs", tp_funcs),
    F_U32("ti_flags", ti_flags),
    F_U32("ti_cpu", ti_cpu),
    F_U64("target_bounds_lo", target_bounds_lo),
    F_U64("target_bounds_hi", target_bounds_hi),
    F_U32("selinux_window_back", selinux_window_back),
    F_U32("mnb_head_off", mnb_head_off),
    F_U32("tp_name_off", tp_name_off),
    F_U32("kp_hlist_off", kp_hlist_off),
    F_U32("kp_list_off", kp_list_off),
    F_U32("kp_addr_off", kp_addr_off),
    F_U32("kp_pre_off", kp_pre_off),
    F_U64("gate_strtab_hint", gate_strtab_hint),
    F_U32("gate_idx_rel_off", gate_idx_rel_off),
    F_U32("gate_entry_len", gate_entry_len),
};

static const int NFIELDS = (int)(sizeof(FIELDS) / sizeof(FIELDS[0]));

static int is_num_char(unsigned char c)
{
    return isalnum(c) || c == 'x' || c == 'X';
}

int prof_load(const char *path)
{
    FILE *f = fopen(path, "r");
    char line[512];
    unsigned char *seen;
    int lineno = 0;

    if (!f) {
        wlog("[prof] cannot open %s errno=%d\n", path, errno);
        return -1;
    }
    memset(&g_p, 0, sizeof(g_p));
    seen = calloc((size_t)NFIELDS, 1);
    if (!seen) {
        fclose(f);
        return -1;
    }

    while (fgets(line, sizeof(line), f)) {
        char *p = line, *eq, *val;
        size_t len;
        int idx = -1;

        lineno++;
        len = strlen(line);
        while (len > 0 && (line[len - 1] == '\n' || line[len - 1] == '\r' ||
                           line[len - 1] == ' ' || line[len - 1] == '\t'))
            line[--len] = 0;
        while (*p == ' ' || *p == '\t') p++;
        if (*p == 0 || *p == '#') continue;

        eq = strchr(p, '=');
        if (!eq) {
            wlog("[prof] line %d: missing '='\n", lineno);
            goto bad;
        }
        *eq = 0;
        val = eq + 1;
        while (*val == ' ' || *val == '\t') val++;
        {
            size_t kl = strlen(p);
            while (kl > 0 && (p[kl - 1] == ' ' || p[kl - 1] == '\t'))
                p[--kl] = 0;
        }
        for (int i = 0; i < NFIELDS; i++) {
            if (strcmp(p, FIELDS[i].key) == 0) { idx = i; break; }
        }
        if (idx < 0) {
            wlog("[prof] unknown key '%s' line %d\n", p, lineno);
            goto bad;
        }
        if (seen[idx]) {
            wlog("[prof] duplicate key '%s'\n", p);
            goto bad;
        }
        seen[idx] = 1;

        if (FIELDS[idx].is_str) {
            char *dst = (char *)((char *)&g_p + FIELDS[idx].off);
            size_t vl = strlen(val);

            if (vl == 0 || vl >= 128) goto bad;
            for (size_t j = 0; j < vl; j++) {
                if (isspace((unsigned char)val[j]) || (unsigned char)val[j] < 0x20)
                    goto bad;
            }
            memcpy(dst, val, vl + 1);
        } else {
            unsigned long long v;
            char *endp = NULL;

            if (val[0] == '-' || val[0] == 0) goto bad;
            for (const char *c = val; *c; c++)
                if (!is_num_char((unsigned char)*c)) goto bad;
            errno = 0;
            v = strtoull(val, &endp, 0);
            if (errno != 0 || endp == val || *endp != 0) goto bad;
            if (FIELDS[idx].max_val_u32 && v > 0xffffffffULL) goto bad;
            if (FIELDS[idx].max_val_u32)
                *(unsigned int *)((char *)&g_p + FIELDS[idx].off) = (unsigned int)v;
            else
                *(unsigned long long *)((char *)&g_p + FIELDS[idx].off) = v;
        }
    }
    fclose(f);

    for (int i = 0; i < NFIELDS; i++) {
        if (!seen[i]) {
            wlog("[prof] missing required key '%s'\n", FIELDS[i].key);
            free(seen);
            return -1;
        }
    }
    free(seen);

    if (g_p.selinux_window_back != 7 || g_p.gate_entry_len != 14 ||
        g_p.gate_idx_rel_off != 14) {
        wlog("[prof] unsupported window/gate geometry\n");
        return -1;
    }
    if (g_p.timer_site_low21 != (g_p.timer_site_static & 0x1fffffULL)) {
        wlog("[prof] timer site low21 inconsistent\n");
        return -1;
    }
    if (g_p.target_bounds_lo >= g_p.target_bounds_hi ||
        !is_kernel_ptr(g_p.target_bounds_lo) || !is_kernel_ptr(g_p.target_bounds_hi)) {
        wlog("[prof] bad target bounds\n");
        return -1;
    }
    return 0;

bad:
    fclose(f);
    free(seen);
    wlog("[prof] rejected profile line %d\n", lineno);
    return -1;
}
