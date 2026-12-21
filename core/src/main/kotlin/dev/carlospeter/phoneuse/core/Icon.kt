package dev.carlospeter.phoneuse.core

/** The 128 px connector icon, sent in the MCP server info and served as the site's favicon. */
object Icon {
    const val BASE64 =
        "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAMAAAD04JH5AAABgFBMVEX//////v/+/v/+/f79/f79/P78/P3W8u+n5NtP5cFP4MBP3sDJx+Fsw7" +
        "96jLNwdbNoWtplVtdjVdRiVNFhU81VVqZeUsZeUcldUMdcUMZcT8VbT8NaTsBZTb5YTLxXTLpWS7hVSrZUSrRTSbJSSLFSSK9RRrFRSaZQRqtP" +
        "RqlPRahMRqJORKdNRKVNRKRKRJ9MQ6NMQ6FLQqFLQqBKQp9KQ51JQZ1JQZpJQJ5IQJpHP5lHP5dGP5dGPpZGP5NGPpVFPpNFPZNEPpBEPZJEPZ" +
        "FDPY5HOZ1DPJBDPI5CPI5CO41CO4xBO4w/N5VBPIlBOopAOopAOok/Ooc/OYg/OYY+OIQ9OII9N4I8N4E8NoA8N347Nn87Nn47N3w8NX86NXw5" +
        "NXs+Mok5NHs4NHk4M3c3M3g3M3U3MnU2MnQ2MnM1MXE0MHEzMG0yL2syMGgxLmkwLWYxK24uK2QtK2IsKl8rKVwqKVspKFgoJ1YoJlsmJlIlJU" +
        "8jJEwjI08hIUYfH0YaA+rLAAALP0lEQVR42sWb+1fTyhaAh96artKSeu81XJWXiIBYkIf2tPiIWm1UoFWxtAjSQyugKPJUzqnK4V8/e5K0mUlm" +
        "T5L7w+n84FquRft988hk9t5TctHT/m21/9D2X2iXzPY/s12+fOXK1at9fX39/f0D0AYHh4aGrkEbHh6+fn1kZOTGjRujo6M3oU1M3Lo1OTk5NX" +
        "V7ZmZ2du7O3bu/QcvOz8/fu3//wcNHjx8/efr02XMSkn85KP+mD/+RxfcK/LP9f/6CdIbf6v8Lt8A/zn9JOstfWCCd7f/CIuls/xeXSIf5jEBQ" +
        "vmkw2DIwBUyD0VHbIAz/1SsSnH+1t6/fQttdHx4G8JjVrL1nkraJifFbQfv/6jUJuP9d6e0bHB4e6OVaazyGzEa1rmvXR2cMw5gavx2o/6/fkG" +
        "D97+27NnBRTcaUAC2WVFNzxtztQHxbwId/uXewT01GSPCWVMeLs7MB+G9JAD6MvhqDb70QjUYCtOgFBf44phq5tD/fFPDjD/QmCYlGQwwAiYJD" +
        "UivO+vLLJAD/YoxcCDP+ZosoJJYqTs/78EHAn68Qxfle39b+U/hYqpjx4a8Qv/XX1xtr8SMXosGG35aIEkUrZuX8lgD6/PcOJlv8qPnl/s3+U7" +
        "pqSezeAznfFsCf/0HV5sPYKvCAi/cfjW2ppEK6IvYsJItZKb9CpPwrfZcUa1bhn2QvbLnY/js5NTMzM0dbrlgcT5ofIKQrCpNwX8avEun+33st" +
        "CeNo9l9Rx4YHsPfPBLwCweE2tNnZ2XSumFIsAxiC+n0ZnwrI3n+9ijWY0S51bCDw+/dOGgyi9INdERiCRzh/dZVI33+wAqLW+kuG4MP2ly7an1" +
        "SIWr+P9x8EpP2/lowo5gJQBkKeP7LFpPXYwDLU8f6vviPy80fMnEqFDkC480/GHgJwzzx/jPPXiYw/cMlaS13R1NhQuPNX9uG49dkI0erPcP57" +
        "IuH3DaZIl/kdscHQ5z9nDlL1ZzgfBPDx7xtWyb/sJTgU9vxJBRR7Feo4/3ciOX/yAiHPv9m6I5DH+aYAev5lBEKfv+9zAiifCqDnf5dAuPM/J4" +
        "DyNzeJJP7oH2MFQsYfnADa/80GkcQ//WMpRyBs/MMKFND+N2wBcfw1wAgMh42/GIH1As7/QCTxHysQOv7THYFGAeebAlj86RIIF3+yAos4f5tI" +
        "4t9BTkDMn5ubFcc/vADG3wIBPP5mBRB+TtOMaWH8wwqU0P5v7xBJ/D/kCNwcEfLThtpjTAvjH14A6/+OLSDOP/ACwvnPJRJ3c8L4ixHYLuH8j0" +
        "SS/2AEJkfEfC0R14yMKP7KcwIY/9MnIsm/uAS8/LSRisdVIyOK/zgBtP+fdokk/3ONERA/f7meeDwhzn+5BJD+74IAnn+iAtGWgJCvJbrpHGQF" +
        "8V9+3RFYxvmfiST/5RZw86dhBhKJeMoQxX+FhiNQxvmmAJZ/G+YFvPuf0UMFeu6J4k9OAOd/JpL8Hysg4ufSiW7atIeC/BcngPO/EEn+8fpkW2" +
        "BGkP83Z6AbFkGqKIg/Fx2BLys4/wuR5D85Ae/7J0NngAr0PHngjT8ZgaMVnA8CeP6VE/DwzRkw5yAx/cQbf5a2HYEKzt8jkvzviCMwd9Pz/s0Y" +
        "Wtzix7XiA0/8yQngfCqA5p9ZgQnP+9+eAXMOnuue+JMTwPkggOe/GYHchOf8Md+ege5Exhv/8gIo/yuR5N95ARe/PQPmHNQ98ScrsIbzqQCe/5" +
        "9xBNz5b2cGzDmo6/kCrX84529eAOWDgKT+4AgYt9jnL5OZN4zphCOQ0Ov1hULhJc2/2+e/ZVYA5x8QCZ8TaPPvZnJA13rsFWCvAlUDh1dLS+3z" +
        "b5kTQPmmAFZ/GZ1zBKbs98+0TY/H420+HQP4b4+Wr9fflt4sm+ef8hdGAOdTAbT+wwrQ+kOa0tM2PcHwwSDhOKyUl8srFVZgA+eDgKT+xAqk00" +
        "DXUiK626FWq4LAESOA8w+JrP5sOAJzLXq3kN526DYdSrXGO04A5YMAXn9jBTTVj847pHRWAOcfEkn9jxMwx77bj08NuulMqBojsInzqQCaf5pg" +
        "BHJGDqagO8gUdEP3ax9rrADOBwE8/8UKpKd/M4x52TJoL4B8rdF4t1phBD6g/ONjIsm/sQJQ/clksobxMJ2SPoaFWqO2Wlldf88JoP23BLD80y" +
        "1G4I4Zf2Wz9x4Wn2SwjahUq9UqFev8tcYIbKH9NwXQ/BcrkHHivwdPisUsvxXb9KoVgJjnH04A558QSf6NEShy8Z+uP12o6+zLyNwAy1b+2zp/" +
        "MQLHOzj/hEjyf1OsgCv+eqzXuddxCbZfLv/FCeB8KoDmvzgBd/yXr3MHkmV3/LnBCyD8b9+IJP93mxHIuuPPwoLeXgWJwkrZHX/yAlj/QUCS/+" +
        "MF3PFXoe4cSmsePi+A9p8K4Pm3NCvgib8LdedYXit74l9WYBfnfyOS/N9MkRHwxJ8vX+VbM5CveuPvTUfgZBfnfyeS/N8sJ+CNP+ut0EzA32YE" +
        "mrs4HwTw/CMn4OUvWXNAZ2DFG39/YAQ+4/zvRJL/5AQE9de39hzkaxVv/M0LoPxTIqs/MgLC+mvdTFAkqs7+55y/t1gBnA8CeP43wwl4+SU6B5" +
        "AeaFQE+a+tY0dgD+efEkn+mRMQ1H+Xq3mapNJhBrzx9w4ngPL/IJL8Nysgrv9WaZquKsx/cAI4HwTw/DsroIv4yzUtTmdAlH9wCyD8P4gk/88L" +
        "COq/5Xd5eAgbq6L8g0sA45sCWP0h6wjUdXH9uZZIrNaE+Y+dk5ZACgRQ/p9EVv9lBYT8SkPt+bgqzH/sNh2BfZxvCmD1F1ZAXH+u1HStsSbMf7" +
        "gFEP6fRFp/ZgSQ+nOthuR/HAGVCmB8EJDVnx2BPFZ/XkPyP5+5EUD5P4is/swKvFyQ1F8F8T8ngPNBQFZ/ZgRC8j0CCP8HkdafHYFCSP7eHi+A" +
        "8amApP7MCITkf2UFDnE+COD1z0e8QCg+L4DzfxJJ/VVnBBZD8lmBs0OcDwKy+jMjEJJ/wAng/J9EWn9mBELyvQJi/k8iuX+s1zXzKlCUxELzD/" +
        "ab1j04KnCC80EAv3/8bGm8dSlOq74Jxz843mldZMo3T1D+r19Eev/5ZcycA5/6r4i/30y1rnLtNfH+UwEJH6qfEeuGZmxlORT/0JmBJAwA2n8Q" +
        "kN2/ztftC51RSHOUwvD3zlLt63xnJxL+LyK7//3itW7d6IxElRQYVKtB+c2SdaERrhdvNL9J+L+I9P53q/pIpzJ1tFquVNr3f2j8t0Xr3584/t" +
        "eD/f39w7N8zCx70xk4k/JBQHb/e7GebvWEKOry0fbv6238B8DvePCw/JvNY1Wxb/YqkRIISPh/EfnvDwqN9rVeel9dK625+r/r7v/Brk5vwreu" +
        "9ao+fFNAdv/87Ur7YrO5qGP+jS7aFj92cirnUwHp/ffSu2xrOGFBBbvirkTbV7thAuR8EPC5f19qaMzl9kjUt0WYy+2aL/8v4nf/H+pvGlxv/3" +
        "+u9wP/xI//F/Hjr0ABTk+SkAp0A01u+PffFPDhr1TLjQY8V3CzPhoJYAG/8aCLQFFPfwTgg4AfH/bfSvWoZP7KJHCLqRtnp0H45yQAH/bfSuOo" +
        "kqI/8/EbA7gFDz/z0fbPmj7Pv80/J4H46+/X1hpHR5/WdC2b1bmWh1Zi28Z+8+zs9CQgHwQC8WH/29jY2Nz+csS1Y6uZSd9mq32j//0ekH9Ogv" +
        "Kt9x+8AbboO2DX3II/0wCEbsH79A1kNtNF9v538c9JKL6k/ieJP2X8c9JhPgh0ln9OOsw/Jx3mn5MO80Gg9fvbpSX370/Y8599/xGrf/rwf6L8" +
        "c9LZ/oNAZ/t/fv43h9eFNOO78dYAAAAASUVORK5CYII="
    val png: ByteArray get() = java.util.Base64.getDecoder().decode(BASE64)
}
